package com.aerodemo.roster.solver.model;

import static com.aerodemo.roster.rules.testing.PairingBuilder.pairing;
import static com.aerodemo.roster.rules.testing.PairingBuilder.roundTrip;
import static com.aerodemo.roster.rules.testing.SnapshotBuilder.snapshot;
import static com.aerodemo.roster.solver.model.SolverFixtures.ENGINE;
import static com.aerodemo.roster.solver.model.SolverFixtures.crewOf;
import static com.aerodemo.roster.solver.model.SolverFixtures.params;
import static com.aerodemo.roster.solver.model.SolverFixtures.solve;
import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.rules.AbsenceType;
import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RoleGroup;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.rules.RulesConfig;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.WeekMode;
import com.aerodemo.roster.rules.testing.CrewBuilder;
import com.aerodemo.roster.rules.testing.Properties;
import com.aerodemo.roster.rules.testing.SnapshotBuilder;
import com.aerodemo.roster.rules.testing.TestRules;
import com.aerodemo.roster.rules.testing.Wib;
import com.aerodemo.roster.solver.model.SolveResult.Outcome;
import com.aerodemo.roster.solver.model.SolveResult.Proposal;
import com.aerodemo.roster.solver.model.SolveResult.UnfillablePairing;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.jetCheck.Generator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** PRD 17.6 items 1 to 6 and the constraints of PRD 17.3, on the pure model. */
class RosterSolverTest {

  private static final Duration BLOCK = Duration.ofMinutes(90);

  /** Six slots per A320 pairing (PRD 19): captain, first officer, purser, three attendants. */
  private static final int SLOTS_PER_PAIRING = 6;

  @BeforeAll
  static void nativeLibraries() {
    SolverFixtures.loadNativeLibraries();
  }

  private static Pairing trip(String code, int day, int hour, int minute) {
    return roundTrip(code, Wib.jan(day, hour, minute), BLOCK);
  }

  /** PRD 17.6 item 1: three captains, three pairings, optimum worked out by hand. */
  @Test
  void smallInstanceReachesTheHandComputedOptimum() {
    Crew a = CrewBuilder.captain("AD-1").absence(AbsenceType.ANNUAL_LEAVE, d(12), d(12)).build();
    Crew b = CrewBuilder.captain("AD-2").build();
    Crew c = CrewBuilder.captain("AD-3").absence(AbsenceType.ANNUAL_LEAVE, d(10), d(10)).build();
    Pairing p1 = trip("P1", 10, 8, 0);
    Pairing p2 = trip("P2", 10, 9, 0);
    Pairing p3 = trip("P3", 12, 8, 0);
    RosterSnapshot snapshot = snapshot().crew(a, b, c).pairing(p1, p2, p3).build();

    SolveResult result = solve(snapshot, params(5));

    // P1 and P2 overlap, A is away on the 12th and C on the 10th: A and B take P1 and P2, and
    // fairness gives P3 to C rather than to B. Every captain flies 3 hours, so hi - lo = 0; the
    // other 15 slots have no crew: objective 15 * 100000.
    assertThat(result.outcome()).isEqualTo(Outcome.SUCCEEDED);
    assertThat(result.stats().optimal()).isTrue();
    assertThat(result.stats().objective()).isEqualTo(1_500_000.0);
    assertThat(crewOf(result.proposals(), p3)).containsExactly(c.id());
    assertThat(crewOf(result.proposals(), p1, p2)).containsExactlyInAnyOrder(a.id(), b.id());
    assertThat(result.stats().suggestions()).isEqualTo(3);
    assertThat(result.stats().unfilledSlots()).isEqualTo(3 * SLOTS_PER_PAIRING - 3);
  }

  /** PRD 17.6 item 2: more slots than crew; every captain is used and the rest stays empty. */
  @Test
  void notEnoughCrewLeavesTheCountedSlotsEmpty() {
    Crew a = CrewBuilder.captain("AD-1").build();
    Crew b = CrewBuilder.captain("AD-2").build();
    Pairing p1 = trip("P1", 10, 8, 0);
    Pairing p2 = trip("P2", 10, 8, 30);
    Pairing p3 = trip("P3", 10, 9, 0);
    RosterSnapshot snapshot = snapshot().crew(a, b).pairing(p1, p2, p3).build();

    SolveResult result = solve(snapshot, params(5));

    assertThat(result.outcome()).isEqualTo(Outcome.SUCCEEDED);
    assertThat(result.proposals())
        .extracting(Proposal::crewId)
        .containsExactlyInAnyOrder(a.id(), b.id());
    assertThat(result.stats().unfilledSlots()).isEqualTo(3 * SLOTS_PER_PAIRING - 2);
    assertThat(result.stats().suggestions()).isEqualTo(2);
  }

  /** PRD 17.6 item 3: two locked assignments that collide make the model infeasible. */
  @Test
  void collidingLockedAssignmentsAreInfeasible() {
    Crew a = CrewBuilder.captain("AD-1").build();
    Pairing p1 = trip("P1", 10, 8, 0);
    Pairing p2 = trip("P2", 10, 9, 0);
    RosterSnapshot snapshot = snapshot().assign(a, p1, p2).build();

    SolveResult result = solve(snapshot, params(5));

    assertThat(result.outcome()).isEqualTo(Outcome.INFEASIBLE);
    assertThat(result.errorMessage()).contains("terkunci");
    assertThat(result.proposals()).isEmpty();
    assertThat(result.stats().status()).isEqualTo("INFEASIBLE");
  }

  /** PRD 17.6 item 4 and PRD 20 property 6: the snapshot plus the suggestions has no ERROR. */
  @Test
  void suggestionsNeverAddAnError() {
    // One solve per case: 50 cases with a 1-second limit; the property needs feasibility, not
    // the optimum, and the fairness weight varies with the case.
    Properties.forAll(
        "solver suggestions are free of ERROR",
        50,
        Generator.integers(1, Integer.MAX_VALUE),
        seed -> {
          Random random = new Random(seed);
          RosterSnapshot snapshot = randomInstance(random);
          SolveResult result = solve(snapshot, params(random.nextInt(11), 1));
          if (result.outcome() != Outcome.SUCCEEDED) {
            return false;
          }
          return ENGINE
              .validate(
                  snapshot.with(asAssignments(result.proposals()), List.of()),
                  TestRules.defaults(),
                  Wib.ZONE,
                  Set.of())
              .violations()
              .stream()
              .noneMatch(v -> v.severity() == Severity.ERROR);
        });
  }

  /** PRD 17.6 item 5: on a symmetric instance fairness 10 spreads no worse than fairness 0. */
  @Test
  void fairnessNarrowsTheWorkloadSpread() {
    Crew[] captains = {
      CrewBuilder.captain("AD-1").build(),
      CrewBuilder.captain("AD-2").build(),
      CrewBuilder.captain("AD-3").build()
    };
    SnapshotBuilder builder = snapshot().crew(captains);
    for (int i = 0; i < 6; i++) {
      builder.pairing(trip("P" + i, 3 + 2 * i, 8, 0));
    }
    RosterSnapshot snapshot = builder.build();

    int spreadFair = spread(snapshot, solve(snapshot, params(10)), captains);
    int spreadNone = spread(snapshot, solve(snapshot, params(0)), captains);

    assertThat(spreadFair).isZero();
    assertThat(spreadFair).isLessThanOrEqualTo(spreadNone);
  }

  /** PRD 17.6 item 6: one second on a large instance ends feasible or as TIMEOUT, within 5 s. */
  @Test
  void oneSecondLimitOnALargeInstanceStopsInTime() {
    RosterSnapshot snapshot = largeInstance();
    long started = System.nanoTime();

    SolveResult result = solve(snapshot, params(5, 1));

    Duration elapsed = Duration.ofNanos(System.nanoTime() - started);
    assertThat(result.outcome()).isIn(Outcome.SUCCEEDED, Outcome.TIMEOUT);
    assertThat(elapsed).isLessThan(Duration.ofSeconds(5));
  }

  @Test
  void twentyFourHourLimitKeepsTwoLongDaysApart() {
    Crew a = CrewBuilder.captain("AD-1").build();
    Pairing morning = trip("AM", 10, 8, 0);
    Pairing night = trip("PM", 10, 22, 30);
    RosterSnapshot snapshot = snapshot().crew(a).pairing(morning, night).build();
    RulesConfig fiveHours = flightTime(Duration.ofHours(5), Duration.ofHours(30));

    assertThat(solve(snapshot, params(0)).proposals()).hasSize(2);
    assertThat(solve(snapshot, fiveHours, params(0)).proposals()).hasSize(1);
  }

  @Test
  void sevenDayLimitCapsTheWeek() {
    Crew a = CrewBuilder.captain("AD-1").build();
    SnapshotBuilder builder = snapshot().crew(a);
    for (int day = 3; day <= 6; day++) {
      builder.pairing(trip("P" + day, day, 8, 0));
    }
    RulesConfig tenHours = flightTime(Duration.ofHours(9), Duration.ofHours(10));

    // Each pairing flies 3 hours: three fit in 10 hours, four do not.
    assertThat(solve(builder.build(), tenHours, params(0)).proposals()).hasSize(3);
  }

  @Test
  void calendarWeekModeCountsMondayToSunday() {
    Crew a = CrewBuilder.captain("AD-1").build();
    SnapshotBuilder builder = snapshot().crew(a);
    // Sunday 10 January and Monday 11 January 2027 fall in different calendar weeks.
    for (int day = 8; day <= 11; day++) {
      builder.pairing(trip("P" + day, day, 8, 0));
    }
    RulesConfig.FlightTime base = TestRules.defaults().flightTime();
    RulesConfig weekly =
        TestRules.withFlightTime(
            new RulesConfig.FlightTime(
                base.appliesTo(),
                base.max24h(),
                Duration.ofHours(7),
                WeekMode.CALENDAR_WEEK,
                base.maxCalendarMonth(),
                base.maxCalendarYear()));

    // Friday to Sunday allow two of three (6 of 7 hours); Monday starts a new week.
    assertThat(solve(builder.build(), weekly, params(0)).proposals()).hasSize(3);
  }

  @Test
  void weeklyRestAllowsSixDutyDatesInSeven() {
    Crew attendant = CrewBuilder.attendant("AD-20").build();
    SnapshotBuilder builder = snapshot().crew(attendant);
    for (int day = 3; day <= 9; day++) {
      builder.pairing(trip("P" + day, day, 8, 0));
    }

    assertThat(solve(builder.build(), params(0)).proposals()).hasSize(6);
  }

  @Test
  void restBelowTheMinimumKeepsTwoDutiesApart() {
    Crew a = CrewBuilder.captain("AD-1").build();
    // Release 12:15, next report 19:30: 7 h 15 min, below the 9-hour cockpit minimum.
    Pairing morning = trip("AM", 10, 8, 0);
    Pairing evening = trip("PM", 10, 20, 30);
    RosterSnapshot snapshot = snapshot().crew(a).pairing(morning, evening).build();

    assertThat(solve(snapshot, params(0)).proposals()).hasSize(1);
  }

  @Test
  void restTowardsALockedDutyExcludesTheCandidate() {
    Crew a = CrewBuilder.captain("AD-1").build();
    Pairing locked = trip("AM", 10, 8, 0);
    Pairing evening = trip("PM", 10, 20, 30);
    RosterSnapshot snapshot = snapshot().assign(a, locked).pairing(evening).build();

    SolveResult result = solve(snapshot, params(0));

    assertThat(crewOf(result.proposals(), evening)).isEmpty();
  }

  @Test
  void chosenCrewTakeTheSmallestFreeSlotsInEmployeeOrder() {
    Pairing p1 = trip("P1", 10, 8, 0);
    Crew locked = CrewBuilder.attendant("AD-20").build();
    Crew second = CrewBuilder.attendant("AD-22").build();
    Crew first = CrewBuilder.attendant("AD-21").build();
    RosterSnapshot snapshot =
        snapshot().assign(locked, p1, Position.FLIGHT_ATTENDANT, 2).crew(second, first).build();

    List<Proposal> proposals = solve(snapshot, params(0)).proposals();

    assertThat(proposals)
        .extracting(Proposal::crewId, Proposal::slotNo)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(first.id(), 1),
            org.assertj.core.groups.Tuple.tuple(second.id(), 3));
  }

  /** PRD 17.3 FDP row and PRD 19: T7-like pairings are reported and left empty. */
  @Test
  void pairingOverTheFdpLimitIsUnfillable() {
    Crew a = CrewBuilder.captain("AD-1").build();
    Pairing longDay =
        pairing("T7")
            .leg("CGK", "DPS", Wib.jan(18, 5, 0), Wib.jan(18, 8, 0))
            .leg("DPS", "CGK", Wib.jan(18, 8, 45), Wib.jan(18, 11, 45))
            .leg("CGK", "DPS", Wib.jan(18, 12, 30), Wib.jan(18, 15, 30))
            .leg("DPS", "CGK", Wib.jan(18, 16, 15), Wib.jan(18, 19, 15))
            .build();
    RosterSnapshot snapshot = snapshot().crew(a).pairing(longDay).build();

    SolveResult result = solve(snapshot, params(5));

    assertThat(result.outcome()).isEqualTo(Outcome.SUCCEEDED);
    assertThat(result.proposals()).isEmpty();
    assertThat(result.stats().unfillablePairings())
        .containsExactly(new UnfillablePairing(longDay.id(), "T7"));
    assertThat(result.stats().unfilledSlots()).isEqualTo(SLOTS_PER_PAIRING);
  }

  /** PRD 17.2: with lockExisting false the period's SOLVER assignments may be replaced. */
  @Test
  void releasedAssignmentsAreRefilled() {
    Crew a = CrewBuilder.captain("AD-1").build();
    Pairing p1 = trip("P1", 10, 8, 0);
    RosterSnapshot snapshot = snapshot().assign(a, p1).build();
    UUID held = SnapshotBuilder.assignmentId(a, p1);

    SolveResult locked =
        new RosterSolver(SolverFixtures.input(snapshot, TestRules.defaults(), Set.of()), params(0))
            .solve();
    SolveResult released =
        new RosterSolver(
                SolverFixtures.input(snapshot, TestRules.defaults(), Set.of(held)), params(0))
            .solve();

    assertThat(crewOf(locked.proposals(), p1)).isEmpty();
    assertThat(crewOf(released.proposals(), p1)).containsExactly(a.id());
  }

  @Test
  void stopBeforeSolvingReturnsStopped() {
    RosterSolver solver =
        new RosterSolver(
            SolverFixtures.input(
                snapshot()
                    .crew(CrewBuilder.captain("AD-1").build())
                    .pairing(trip("P1", 10, 8, 0))
                    .build(),
                TestRules.defaults(),
                Set.of()),
            params(0));
    solver.stop();

    assertThat(solver.solve().outcome()).isEqualTo(Outcome.STOPPED);
  }

  // ---- helpers ----

  private static LocalDate d(int day) {
    return LocalDate.of(2027, 1, day);
  }

  private static RulesConfig flightTime(Duration max24h, Duration max7d) {
    RulesConfig.FlightTime base = TestRules.defaults().flightTime();
    return TestRules.withFlightTime(
        new RulesConfig.FlightTime(
            Set.of(RoleGroup.COCKPIT),
            max24h,
            max7d,
            WeekMode.ROLLING_7_DAYS,
            base.maxCalendarMonth(),
            base.maxCalendarYear()));
  }

  private static int spread(RosterSnapshot snapshot, SolveResult result, Crew... crew) {
    Map<UUID, Long> minutes = new HashMap<>();
    for (Crew member : crew) {
      minutes.put(member.id(), 0L);
    }
    for (Proposal p : result.proposals()) {
      Pairing pairing = snapshot.pairings().get(p.pairingId());
      minutes.merge(
          p.crewId(),
          com.aerodemo.roster.rules.FlightTimes.total(pairing.legs()).toMinutes(),
          Long::sum);
    }
    long hi = minutes.values().stream().mapToLong(Long::longValue).max().orElse(0);
    long lo = minutes.values().stream().mapToLong(Long::longValue).min().orElse(0);
    return (int) (hi - lo);
  }

  private static List<Assignment> asAssignments(List<Proposal> proposals) {
    return proposals.stream()
        .map(
            p ->
                new Assignment(
                    RosterSolver.proposalId(p),
                    p.pairingId(),
                    p.crewId(),
                    p.position(),
                    p.slotNo()))
        .toList();
  }

  private static final String[] DESTINATIONS = {"SUB", "DPS", "KNO", "UPG"};

  /** Random small roster: 2 or 3 crew per position, 6 to 10 pairings in January, no assignments. */
  private static RosterSnapshot randomInstance(Random random) {
    SnapshotBuilder builder = snapshot();
    int no = 1;
    for (Position position : Position.values()) {
      int count = 2 + random.nextInt(2);
      for (int i = 0; i < count; i++) {
        String employeeNo = "AD-" + (100 + no++);
        CrewBuilder crew =
            switch (position) {
              case CAPTAIN -> CrewBuilder.captain(employeeNo);
              case FIRST_OFFICER -> CrewBuilder.firstOfficer(employeeNo);
              case PURSER -> CrewBuilder.purser(employeeNo);
              case FLIGHT_ATTENDANT -> CrewBuilder.attendant(employeeNo);
            };
        if (random.nextInt(4) == 0) {
          int day = 1 + random.nextInt(25);
          crew.absence(AbsenceType.ANNUAL_LEAVE, d(day), d(day + random.nextInt(4)));
        }
        builder.crew(crew.build());
      }
    }
    int pairings = 6 + random.nextInt(5);
    for (int i = 0; i < pairings; i++) {
      int day = 1 + random.nextInt(20);
      int hour = 5 + random.nextInt(14);
      Duration block = Duration.ofMinutes(45 + random.nextInt(180));
      String destination = DESTINATIONS[random.nextInt(DESTINATIONS.length)];
      var departure = Wib.jan(day, hour, 0);
      var arrival = departure.plus(block);
      var back = arrival.plus(Duration.ofMinutes(45));
      var trip = pairing("R" + i).leg("CGK", destination, departure, arrival);
      if (random.nextInt(4) == 0) {
        // Overnight: the return is the next morning, as a second duty.
        var nextDeparture = Wib.jan(day + 1, 6 + random.nextInt(4), 0);
        trip.nextDuty().leg(destination, "CGK", nextDeparture, nextDeparture.plus(block));
      } else {
        trip.leg(destination, "CGK", back, back.plus(block));
      }
      builder.pairing(trip.build());
    }
    return builder.build();
  }

  /** 30 crew as in the seed (PRD 19) and 120 day trips over January. */
  private static RosterSnapshot largeInstance() {
    SnapshotBuilder builder = snapshot();
    List<Crew> crew = new ArrayList<>();
    for (int i = 1; i <= 30; i++) {
      String no = "AD-" + (1000 + i);
      crew.add(
          (i <= 6
                  ? CrewBuilder.captain(no)
                  : i <= 12
                      ? CrewBuilder.firstOfficer(no)
                      : i <= 16 ? CrewBuilder.purser(no) : CrewBuilder.attendant(no))
              .build());
    }
    builder.crew(crew.toArray(Crew[]::new));
    for (int day = 1; day <= 30; day++) {
      for (int k = 0; k < 4; k++) {
        builder.pairing(
            roundTrip("L" + day + "-" + k, Wib.jan(day, 5 + 4 * k, 0), Duration.ofMinutes(100)));
      }
    }
    return builder.build();
  }
}
