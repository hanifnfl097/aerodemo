package com.aerodemo.roster.solver.model;

import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Duty;
import com.aerodemo.roster.rules.DutyCalculator;
import com.aerodemo.roster.rules.FlightTimes;
import com.aerodemo.roster.rules.Leg;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RoleGroup;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.rules.RulesConfig;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.StaticEligibility;
import com.aerodemo.roster.rules.Violation;
import com.aerodemo.roster.rules.WeekMode;
import com.aerodemo.roster.solver.model.SolveResult.Outcome;
import com.aerodemo.roster.solver.model.SolveResult.Proposal;
import com.aerodemo.roster.solver.model.SolveResult.SolveStats;
import com.aerodemo.roster.solver.model.SolveResult.UnfillablePairing;
import com.google.ortools.sat.BoolVar;
import com.google.ortools.sat.CpModel;
import com.google.ortools.sat.CpSolver;
import com.google.ortools.sat.CpSolverStatus;
import com.google.ortools.sat.IntVar;
import com.google.ortools.sat.LinearExpr;
import com.google.ortools.sat.LinearExprBuilder;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

/**
 * The CP-SAT model of PRD 17.2 to 17.5 for one run. Pure: it reads no clock and no database; the
 * worker hands it a snapshot and stores what it returns. One instance solves once; {@link #stop()}
 * may be called from another thread.
 *
 * <p>Decision variables exist only for statically eligible pairs ({@link StaticEligibility}) that
 * keep the minimum rest towards the crew member's locked duties. Flight time is counted in seconds
 * so the model matches the rules exactly; workload for fairness in minutes.
 */
public final class RosterSolver {

  /** Error text for INFEASIBLE (PRD 17.5), shown to the scheduler as is. */
  static final String LOCKED_CONFLICT =
      "Penugasan yang terkunci sudah saling bertentangan, sehingga solver tidak dapat menyusun"
          + " usulan. Periksa pelanggaran periode lalu jalankan ulang.";

  private final SolverInput input;
  private final SolveParams params;
  private final Object lock = new Object();
  private CpSolver solver;
  private boolean stopRequested;

  public RosterSolver(SolverInput input, SolveParams params) {
    this.input = input;
    this.params = params;
  }

  /** Asks a running search to stop (PRD 17.1 step 2); the result is then STOPPED. */
  public void stop() {
    synchronized (lock) {
      stopRequested = true;
      if (solver != null) {
        solver.stopSearch();
      }
    }
  }

  private boolean stopRequested() {
    synchronized (lock) {
      return stopRequested;
    }
  }

  // ---- model data ----

  private record SlotKey(UUID pairingId, Position position) {}

  private record Candidate(Crew crew, Pairing pairing) {}

  private final Map<String, List<Duty>> dutyCache = new HashMap<>();

  private List<Duty> duties(Pairing pairing, RoleGroup group) {
    return dutyCache.computeIfAbsent(
        pairing.id() + "/" + group,
        k -> DutyCalculator.duties(pairing, group, input.config().duty(), null));
  }

  /** Solves and re-checks; never throws for model reasons (exceptions become FAILED upstream). */
  public SolveResult solve() {
    RulesConfig config = input.config();
    ZoneId zone = input.zone();
    RosterSnapshot base = input.snapshot().with(List.of(), input.releasedAssignmentIds());

    List<Pairing> toFill =
        input.pairingsToFill().stream()
            .map(base.pairings()::get)
            .filter(java.util.Objects::nonNull)
            .sorted(Comparator.comparing(Pairing::spanStart).thenComparing(Pairing::code))
            .toList();
    Set<UUID> toFillIds = new HashSet<>();
    toFill.forEach(p -> toFillIds.add(p.id()));

    Map<UUID, List<Assignment>> heldByCrew = new HashMap<>();
    Map<SlotKey, Set<Integer>> occupied = new HashMap<>();
    for (Assignment held : base.assignments()) {
      heldByCrew.computeIfAbsent(held.crewId(), k -> new ArrayList<>()).add(held);
      occupied
          .computeIfAbsent(new SlotKey(held.pairingId(), held.position()), k -> new TreeSet<>())
          .add(held.slotNo());
    }

    // R05 is a property of the pairing: one duty over the limit leaves all its slots empty.
    List<UnfillablePairing> unfillable = new ArrayList<>();
    Set<UUID> unfillableIds = new HashSet<>();
    for (Pairing pairing : toFill) {
      for (RoleGroup group : RoleGroup.values()) {
        boolean staffed =
            Position.ofGroup(group).stream().anyMatch(q -> base.required(pairing, q) > 0);
        boolean tooLong =
            duties(pairing, group).stream().anyMatch(d -> d.fdp().compareTo(config.fdpMax()) > 0);
        if (staffed && tooLong && unfillableIds.add(pairing.id())) {
          unfillable.add(new UnfillablePairing(pairing.id(), pairing.code()));
        }
      }
    }

    Map<SlotKey, Integer> need = new LinkedHashMap<>();
    int unfillableSlots = 0;
    for (Pairing pairing : toFill) {
      for (Position position : Position.values()) {
        int required = base.required(pairing, position);
        int locked = occupied.getOrDefault(new SlotKey(pairing.id(), position), Set.of()).size();
        int open = Math.max(0, required - locked);
        if (open == 0) {
          continue;
        }
        if (unfillableIds.contains(pairing.id())) {
          unfillableSlots += open;
        } else {
          need.put(new SlotKey(pairing.id(), position), open);
        }
      }
    }

    List<Crew> crew =
        base.crew().values().stream().sorted(Comparator.comparing(Crew::employeeNo)).toList();
    List<Candidate> candidates = new ArrayList<>();
    for (Crew member : crew) {
      List<Duty> heldDuties = heldDuties(base, heldByCrew.get(member.id()), member.roleGroup());
      for (Pairing pairing : toFill) {
        if (!need.containsKey(new SlotKey(pairing.id(), member.position()))) {
          continue;
        }
        if (!StaticEligibility.check(
                base, member.id(), pairing.id(), member.position(), config, zone)
            .eligible()) {
          continue;
        }
        if (restConflict(heldDuties, duties(pairing, member.roleGroup()), member.roleGroup())) {
          continue;
        }
        candidates.add(new Candidate(member, pairing));
      }
    }

    CpModel model = new CpModel();
    Map<Candidate, BoolVar> x = new LinkedHashMap<>();
    for (Candidate c : candidates) {
      x.put(c, model.newBoolVar("x_" + c.crew().employeeNo() + "_" + c.pairing().code()));
    }
    Map<SlotKey, IntVar> unfilled = new LinkedHashMap<>();
    need.forEach(
        (slot, open) -> {
          IntVar u = model.newIntVar(0, open, "u_" + slot.pairingId() + "_" + slot.position());
          unfilled.put(slot, u);
          LinearExprBuilder filled = LinearExpr.newBuilder().add(u);
          x.forEach(
              (c, var) -> {
                if (c.pairing().id().equals(slot.pairingId())
                    && c.crew().position() == slot.position()) {
                  filled.add(var);
                }
              });
          model.addEquality(filled, open);
        });

    addLockedConflicts(model, base, heldByCrew, toFillIds);

    Map<UUID, List<Candidate>> byCrew = new LinkedHashMap<>();
    candidates.forEach(c -> byCrew.computeIfAbsent(c.crew().id(), k -> new ArrayList<>()).add(c));
    for (List<Candidate> own : byCrew.values()) {
      Crew member = own.getFirst().crew();
      List<Assignment> held = heldByCrew.getOrDefault(member.id(), List.of());
      addPairConflicts(model, x, own);
      if (config.flightTime().appliesTo(member.roleGroup())) {
        List<Leg> heldLegs = legsOf(base, held);
        addFlightTimeLimits(model, x, own, heldLegs, member);
      }
      addWeeklyRest(model, x, own, heldDuties(base, held, member.roleGroup()), member.roleGroup());
    }

    LinearExprBuilder objective = LinearExpr.newBuilder();
    unfilled.values().forEach(u -> objective.addTerm(u, params.unfilledWeight()));
    if (params.fairness() > 0) {
      addFairness(model, x, byCrew, base, heldByCrew, toFillIds, objective);
    }
    model.minimize(objective);

    int numVariables = model.model().getVariablesCount();
    int numConstraints = model.model().getConstraintsCount();

    CpSolver cp = new CpSolver();
    cp.getParameters()
        .setMaxTimeInSeconds(params.timeLimitSeconds())
        .setNumSearchWorkers(params.workers())
        .setRandomSeed(SolveParams.RANDOM_SEED)
        .setLogSearchProgress(false);
    synchronized (lock) {
      if (stopRequested) {
        return stopped(numVariables, numConstraints, unfillable);
      }
      solver = cp;
    }
    CpSolverStatus status = cp.solve(model);
    long wallTimeMs = Math.round(cp.wallTime() * 1000);

    if (status == CpSolverStatus.INFEASIBLE) {
      return new SolveResult(
          Outcome.INFEASIBLE,
          List.of(),
          stats(status, cp, wallTimeMs, numVariables, numConstraints, 0, 0, 0, unfillable),
          LOCKED_CONFLICT);
    }
    if (status != CpSolverStatus.OPTIMAL && status != CpSolverStatus.FEASIBLE) {
      if (stopRequested()) {
        return stopped(numVariables, numConstraints, unfillable);
      }
      Outcome outcome = status == CpSolverStatus.UNKNOWN ? Outcome.TIMEOUT : Outcome.FAILED;
      return new SolveResult(
          outcome,
          List.of(),
          stats(status, cp, wallTimeMs, numVariables, numConstraints, 0, 0, 0, unfillable),
          outcome == Outcome.FAILED ? "CP-SAT status " + status : null);
    }

    List<Proposal> chosen = proposals(cp, x, occupied, base);
    int totalOpen = unfillableSlots + need.values().stream().mapToInt(Integer::intValue).sum();
    List<Proposal> kept = recheck(base, chosen);
    int dropped = chosen.size() - kept.size();
    return new SolveResult(
        Outcome.SUCCEEDED,
        kept,
        stats(
            status,
            cp,
            wallTimeMs,
            numVariables,
            numConstraints,
            totalOpen - kept.size(),
            kept.size(),
            dropped,
            unfillable),
        null);
  }

  // ---- constraints ----

  private List<Duty> heldDuties(RosterSnapshot base, List<Assignment> held, RoleGroup group) {
    if (held == null) {
      return List.of();
    }
    List<Duty> out = new ArrayList<>();
    for (Assignment assignment : held) {
      Pairing pairing = base.pairings().get(assignment.pairingId());
      if (pairing != null) {
        out.addAll(duties(pairing, group));
      }
    }
    return out;
  }

  private static List<Leg> legsOf(RosterSnapshot base, List<Assignment> held) {
    List<Leg> legs = new ArrayList<>();
    for (Assignment assignment : held) {
      Pairing pairing = base.pairings().get(assignment.pairingId());
      if (pairing != null) {
        legs.addAll(pairing.legs());
      }
    }
    return legs;
  }

  /** R06 and R07 without reduced rest (PRD 17.3): kokpit and cabin both need the standard rest. */
  private Duration minimumRest(RoleGroup group) {
    RulesConfig.Rest rest = input.config().rest();
    return group == RoleGroup.COCKPIT ? rest.minCockpit() : rest.standardCabin();
  }

  /** Overlapping duties, or a gap between two duties shorter than the minimum rest. */
  private boolean restConflict(List<Duty> first, List<Duty> second, RoleGroup group) {
    Duration minimum = minimumRest(group);
    for (Duty a : first) {
      for (Duty b : second) {
        Duty earlier = a.report().isBefore(b.report()) ? a : b;
        Duty later = earlier == a ? b : a;
        if (Duration.between(earlier.release(), later.report()).compareTo(minimum) < 0) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Locked assignments of the period that already collide (R12) cannot both stay: the model gets an
   * unsatisfiable constraint and CP-SAT reports INFEASIBLE (PRD 17.5, 17.6 item 3).
   */
  private static void addLockedConflicts(
      CpModel model,
      RosterSnapshot base,
      Map<UUID, List<Assignment>> heldByCrew,
      Set<UUID> toFillIds) {
    for (List<Assignment> held : heldByCrew.values()) {
      List<Pairing> inPeriod =
          held.stream()
              .filter(a -> toFillIds.contains(a.pairingId()))
              .map(a -> base.pairings().get(a.pairingId()))
              .sorted(Comparator.comparing(Pairing::spanStart))
              .toList();
      for (int i = 0; i < inPeriod.size(); i++) {
        for (int j = i + 1; j < inPeriod.size(); j++) {
          if (overlaps(inPeriod.get(i), inPeriod.get(j))) {
            IntVar one = model.newConstant(1);
            model.addLessOrEqual(LinearExpr.newBuilder().add(one).add(one), 1);
          }
        }
      }
    }
  }

  private static boolean overlaps(Pairing a, Pairing b) {
    return a.spanStart().isBefore(b.spanEnd()) && b.spanStart().isBefore(a.spanEnd());
  }

  /** Time clash and short rest between two candidates of one crew member (PRD 17.3). */
  private void addPairConflicts(CpModel model, Map<Candidate, BoolVar> x, List<Candidate> own) {
    RoleGroup group = own.getFirst().crew().roleGroup();
    for (int i = 0; i < own.size(); i++) {
      for (int j = i + 1; j < own.size(); j++) {
        Pairing a = own.get(i).pairing();
        Pairing b = own.get(j).pairing();
        if (overlaps(a, b) || restConflict(duties(a, group), duties(b, group), group)) {
          model.addLessOrEqual(
              LinearExpr.newBuilder().add(x.get(own.get(i))).add(x.get(own.get(j))), 1);
        }
      }
    }
  }

  /** R01 to R04 for one crew member (PRD 17.3), in seconds of block time. */
  private void addFlightTimeLimits(
      CpModel model,
      Map<Candidate, BoolVar> x,
      List<Candidate> own,
      List<Leg> heldLegs,
      Crew crew) {
    RulesConfig.FlightTime limits = input.config().flightTime();
    ZoneId zone = input.zone();
    List<Leg> allLegs = new ArrayList<>(heldLegs);
    own.forEach(c -> allLegs.addAll(c.pairing().legs()));

    addRollingWindows(model, x, own, heldLegs, allLegs, Duration.ofHours(24), limits.max24h());
    if (limits.weekMode() == WeekMode.ROLLING_7_DAYS) {
      addRollingWindows(model, x, own, heldLegs, allLegs, Duration.ofDays(7), limits.max7d());
    } else {
      addBuckets(
          model,
          x,
          own,
          heldLegs,
          leg ->
              leg.departure()
                  .atZone(zone)
                  .toLocalDate()
                  .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
          week -> Duration.ZERO,
          limits.max7d());
    }
    addBuckets(
        model,
        x,
        own,
        heldLegs,
        leg -> YearMonth.from(leg.departure().atZone(zone)),
        month -> Duration.ZERO,
        limits.maxCalendarMonth());
    addBuckets(
        model,
        x,
        own,
        heldLegs,
        leg -> leg.departure().atZone(zone).getYear(),
        year -> crew.baselineFlightTimeByYear().getOrDefault(year, Duration.ZERO),
        limits.maxCalendarYear());
  }

  /**
   * Rolling windows starting at each departure and ending at each arrival (PRD 17.3); windows that
   * cannot exceed the limit even with every candidate taken are dropped.
   */
  private static void addRollingWindows(
      CpModel model,
      Map<Candidate, BoolVar> x,
      List<Candidate> own,
      List<Leg> heldLegs,
      List<Leg> allLegs,
      Duration length,
      Duration limit) {
    Set<List<Instant>> seen = new HashSet<>();
    for (Leg leg : allLegs) {
      for (Instant[] window :
          List.of(
              new Instant[] {leg.departure(), leg.departure().plus(length)},
              new Instant[] {leg.arrival().minus(length), leg.arrival()})) {
        if (!seen.add(List.of(window[0], window[1]))) {
          continue;
        }
        long locked = FlightTimes.in(heldLegs, window[0], window[1]).toSeconds();
        LinearExprBuilder sum = LinearExpr.newBuilder();
        long most = locked;
        boolean any = false;
        for (Candidate c : own) {
          long seconds = FlightTimes.in(c.pairing().legs(), window[0], window[1]).toSeconds();
          if (seconds > 0) {
            sum.addTerm(x.get(c), seconds);
            most += seconds;
            any = true;
          }
        }
        if (any && most > limit.toSeconds()) {
          model.addLessOrEqual(sum, Math.max(0, limit.toSeconds() - locked));
        }
      }
    }
  }

  /** Calendar buckets (week, month, year) counting whole legs by departure, plus a baseline. */
  private static <K extends Comparable<K>> void addBuckets(
      CpModel model,
      Map<Candidate, BoolVar> x,
      List<Candidate> own,
      List<Leg> heldLegs,
      Function<Leg, K> bucketOf,
      Function<K, Duration> baseline,
      Duration limit) {
    Map<K, Long> locked = new TreeMap<>();
    for (Leg leg : heldLegs) {
      locked.merge(bucketOf.apply(leg), blockSeconds(leg), Long::sum);
    }
    Map<K, Map<Candidate, Long>> terms = new TreeMap<>();
    for (Candidate c : own) {
      for (Leg leg : c.pairing().legs()) {
        terms
            .computeIfAbsent(bucketOf.apply(leg), k -> new LinkedHashMap<>())
            .merge(c, blockSeconds(leg), Long::sum);
      }
    }
    terms.forEach(
        (bucket, perCandidate) -> {
          long fixed = locked.getOrDefault(bucket, 0L) + baseline.apply(bucket).toSeconds();
          long most = fixed + perCandidate.values().stream().mapToLong(Long::longValue).sum();
          if (most > limit.toSeconds()) {
            LinearExprBuilder sum = LinearExpr.newBuilder();
            perCandidate.forEach((c, seconds) -> sum.addTerm(x.get(c), seconds));
            model.addLessOrEqual(sum, Math.max(0, limit.toSeconds() - fixed));
          }
        });
  }

  private static long blockSeconds(Leg leg) {
    return Duration.between(leg.departure(), leg.arrival()).toSeconds();
  }

  /**
   * R08 approximation (PRD 17.3): {@code y[d]} marks a duty date, a locked duty date counts as 1,
   * and every window of {@code window-days} consecutive dates holds at most {@code
   * max-duty-dates-per-7-days} duty dates.
   */
  private void addWeeklyRest(
      CpModel model,
      Map<Candidate, BoolVar> x,
      List<Candidate> own,
      List<Duty> heldDuties,
      RoleGroup group) {
    ZoneId zone = input.zone();
    int windowDays = input.config().weeklyFree().windowDays();
    int maxDates = params.maxDutyDatesPer7Days();
    Set<LocalDate> heldDates = new HashSet<>();
    heldDuties.forEach(d -> heldDates.addAll(datesOf(d, zone)));

    Map<LocalDate, BoolVar> y = new TreeMap<>();
    for (Candidate c : own) {
      for (Duty duty : duties(c.pairing(), group)) {
        for (LocalDate date : datesOf(duty, zone)) {
          if (heldDates.contains(date)) {
            continue;
          }
          BoolVar dutyDate =
              y.computeIfAbsent(
                  date, d -> model.newBoolVar("y_" + c.crew().employeeNo() + "_" + d));
          model.addImplication(x.get(c), dutyDate);
        }
      }
    }
    if (y.isEmpty()) {
      return;
    }
    LocalDate first = ((TreeMap<LocalDate, BoolVar>) y).firstKey().minusDays(windowDays - 1L);
    LocalDate last = ((TreeMap<LocalDate, BoolVar>) y).lastKey();
    for (LocalDate start = first; !start.isAfter(last); start = start.plusDays(1)) {
      int fixed = 0;
      LinearExprBuilder sum = LinearExpr.newBuilder();
      int open = 0;
      for (int i = 0; i < windowDays; i++) {
        LocalDate date = start.plusDays(i);
        if (heldDates.contains(date)) {
          fixed++;
        } else if (y.containsKey(date)) {
          sum.add(y.get(date));
          open++;
        }
      }
      if (open > 0 && fixed + open > maxDates) {
        model.addLessOrEqual(sum, Math.max(0, maxDates - fixed));
      }
    }
  }

  /** Calendar dates in the zone that a duty touches, from report to the instant before release. */
  private static List<LocalDate> datesOf(Duty duty, ZoneId zone) {
    LocalDate from = duty.report().atZone(zone).toLocalDate();
    LocalDate to = duty.release().minusNanos(1).atZone(zone).toLocalDate();
    List<LocalDate> dates = new ArrayList<>();
    for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
      dates.add(d);
    }
    return dates;
  }

  /**
   * Workload spread (PRD 17.4): per position, {@code hi - lo} over the period flight minutes of
   * crew members with at least one candidate.
   */
  private void addFairness(
      CpModel model,
      Map<Candidate, BoolVar> x,
      Map<UUID, List<Candidate>> byCrew,
      RosterSnapshot base,
      Map<UUID, List<Assignment>> heldByCrew,
      Set<UUID> toFillIds,
      LinearExprBuilder objective) {
    Map<Position, List<List<Candidate>>> byPosition = new TreeMap<>();
    byCrew
        .values()
        .forEach(
            own ->
                byPosition
                    .computeIfAbsent(own.getFirst().crew().position(), k -> new ArrayList<>())
                    .add(own));
    byPosition.forEach(
        (position, members) -> {
          long upper = 0;
          List<LinearExprBuilder> loads = new ArrayList<>();
          for (List<Candidate> own : members) {
            long locked = 0;
            for (Assignment held : heldByCrew.getOrDefault(own.getFirst().crew().id(), List.of())) {
              if (toFillIds.contains(held.pairingId())) {
                locked += minutes(base.pairings().get(held.pairingId()));
              }
            }
            LinearExprBuilder load = LinearExpr.newBuilder().add(locked);
            long most = locked;
            for (Candidate c : own) {
              long m = minutes(c.pairing());
              load.addTerm(x.get(c), m);
              most += m;
            }
            upper = Math.max(upper, most);
            loads.add(load);
          }
          IntVar hi = model.newIntVar(0, upper, "hi_" + position);
          IntVar lo = model.newIntVar(0, upper, "lo_" + position);
          for (LinearExprBuilder load : loads) {
            model.addGreaterOrEqual(hi, load);
            model.addLessOrEqual(lo, load);
          }
          objective.addTerm(hi, params.fairness()).addTerm(lo, -params.fairness());
        });
  }

  private static long minutes(Pairing pairing) {
    return FlightTimes.total(pairing.legs()).toMinutes();
  }

  // ---- results ----

  /** Chosen crew per slot, by employee number, into the smallest free slot numbers (PRD 17.2). */
  private static List<Proposal> proposals(
      CpSolver cp,
      Map<Candidate, BoolVar> x,
      Map<SlotKey, Set<Integer>> occupied,
      RosterSnapshot base) {
    Map<SlotKey, List<Crew>> chosen = new LinkedHashMap<>();
    x.forEach(
        (c, var) -> {
          if (cp.booleanValue(var)) {
            chosen
                .computeIfAbsent(
                    new SlotKey(c.pairing().id(), c.crew().position()), k -> new ArrayList<>())
                .add(c.crew());
          }
        });
    List<Proposal> proposals = new ArrayList<>();
    chosen.forEach(
        (slot, members) -> {
          members.sort(Comparator.comparing(Crew::employeeNo));
          Set<Integer> taken = occupied.getOrDefault(slot, Set.of());
          int slotNo = 1;
          for (Crew member : members) {
            while (taken.contains(slotNo)) {
              slotNo++;
            }
            proposals.add(new Proposal(slot.pairingId(), member.id(), slot.position(), slotNo));
            slotNo++;
          }
        });
    return proposals;
  }

  /**
   * PRD 17.5: validate the snapshot plus every proposal with the rule engine; while an ERROR names
   * a proposal, drop the latest proposal it names and validate again.
   */
  private List<Proposal> recheck(RosterSnapshot base, List<Proposal> proposals) {
    List<Proposal> kept = new ArrayList<>(proposals);
    while (!kept.isEmpty()) {
      Map<UUID, Proposal> byId = new LinkedHashMap<>();
      for (Proposal p : kept) {
        byId.put(proposalId(p), p);
      }
      List<Assignment> added =
          byId.entrySet().stream()
              .map(
                  e ->
                      new Assignment(
                          e.getKey(),
                          e.getValue().pairingId(),
                          e.getValue().crewId(),
                          e.getValue().position(),
                          e.getValue().slotNo()))
              .toList();
      Set<UUID> scope = new HashSet<>();
      kept.forEach(p -> scope.add(p.crewId()));
      List<Violation> violations =
          input
              .engine()
              .validate(base.with(added, List.of()), input.config(), input.zone(), scope)
              .violations();
      Proposal drop = null;
      for (Violation v : violations) {
        if (v.severity() != Severity.ERROR) {
          continue;
        }
        Proposal latest =
            v.assignmentIds().stream()
                .map(byId::get)
                .filter(java.util.Objects::nonNull)
                .max(Comparator.comparing(p -> base.pairings().get(p.pairingId()).spanStart()))
                .orElse(null);
        if (latest != null) {
          drop = latest;
          break;
        }
      }
      if (drop == null) {
        break;
      }
      kept.remove(drop);
    }
    return kept;
  }

  /** Stable id of a proposal while re-checking, so violations name it. */
  static UUID proposalId(Proposal p) {
    return UUID.nameUUIDFromBytes(
        ("proposal/" + p.pairingId() + "/" + p.crewId() + "/" + p.position() + "/" + p.slotNo())
            .getBytes(StandardCharsets.UTF_8));
  }

  private static SolveStats stats(
      CpSolverStatus status,
      CpSolver cp,
      long wallTimeMs,
      int numVariables,
      int numConstraints,
      int unfilledSlots,
      int suggestions,
      int dropped,
      List<UnfillablePairing> unfillable) {
    boolean solved = status == CpSolverStatus.OPTIMAL || status == CpSolverStatus.FEASIBLE;
    return new SolveStats(
        status.name(),
        status == CpSolverStatus.OPTIMAL,
        solved ? cp.objectiveValue() : 0,
        solved ? cp.bestObjectiveBound() : 0,
        wallTimeMs,
        numVariables,
        numConstraints,
        unfilledSlots,
        suggestions,
        dropped,
        unfillable);
  }

  private static SolveResult stopped(
      int numVariables, int numConstraints, List<UnfillablePairing> unfillable) {
    return new SolveResult(
        Outcome.STOPPED,
        List.of(),
        new SolveStats(
            "STOPPED", false, 0, 0, 0, numVariables, numConstraints, 0, 0, 0, unfillable),
        null);
  }
}
