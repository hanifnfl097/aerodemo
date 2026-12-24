package com.aerodemo.roster.api.pairing;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ApiException.IssueKey;
import com.aerodemo.roster.api.common.error.Constraints;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.error.ViolationResponse;
import com.aerodemo.roster.api.common.error.ViolationViews;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.pairing.PairingDtos.AssignedCrew;
import com.aerodemo.roster.api.pairing.PairingDtos.CandidateResponse;
import com.aerodemo.roster.api.pairing.PairingDtos.ComplementSlot;
import com.aerodemo.roster.api.pairing.PairingDtos.DutiesByGroup;
import com.aerodemo.roster.api.pairing.PairingDtos.DutyView;
import com.aerodemo.roster.api.pairing.PairingDtos.FlightBrief;
import com.aerodemo.roster.api.pairing.PairingDtos.LegDetail;
import com.aerodemo.roster.api.pairing.PairingDtos.LegItem;
import com.aerodemo.roster.api.pairing.PairingDtos.LegRequest;
import com.aerodemo.roster.api.pairing.PairingDtos.PairingDetailResponse;
import com.aerodemo.roster.api.pairing.PairingDtos.PairingRequest;
import com.aerodemo.roster.api.pairing.PairingDtos.PairingResponse;
import com.aerodemo.roster.api.period.RosterLocks;
import com.aerodemo.roster.api.validation.RuleValidationPort;
import com.aerodemo.roster.api.validation.RuleValidationPort.CandidateCheck;
import com.aerodemo.roster.api.validation.RuleValidationPort.ProposedAssignment;
import com.aerodemo.roster.persistence.assignment.Assignment;
import com.aerodemo.roster.persistence.assignment.AssignmentRepository;
import com.aerodemo.roster.persistence.common.VersionBumper;
import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.crew.CrewStatus;
import com.aerodemo.roster.persistence.reference.AircraftType;
import com.aerodemo.roster.persistence.reference.AircraftTypeComplement;
import com.aerodemo.roster.persistence.reference.AircraftTypeRepository;
import com.aerodemo.roster.persistence.reference.Airport;
import com.aerodemo.roster.persistence.reference.AirportRepository;
import com.aerodemo.roster.persistence.roster.Flight;
import com.aerodemo.roster.persistence.roster.FlightRepository;
import com.aerodemo.roster.persistence.roster.FlightStatus;
import com.aerodemo.roster.persistence.roster.PairingLeg;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.roster.RosterPairing;
import com.aerodemo.roster.persistence.roster.RosterPairingRepository;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import com.aerodemo.roster.persistence.rules.DutyProperties;
import com.aerodemo.roster.rules.Duty;
import com.aerodemo.roster.rules.DutyCalculator;
import com.aerodemo.roster.rules.FlightTimeLimits;
import com.aerodemo.roster.rules.Leg;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.PairingLegRules;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RoleGroup;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import jakarta.persistence.criteria.Subquery;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pairings and their legs (PRD 7.4, 13.4). Writes hold the shared period lock and require a DRAFT
 * period (rule 6 of PRD 7.4). Leg changes recompute the span copies of existing assignments and
 * re-validate their crew in the same transaction.
 */
@Service
public class PairingService {

  static final Map<String, String> SORTS = Map.of("spanStart", "spanStart", "code", "code");

  private final RosterPairingRepository pairings;
  private final RosterPeriodRepository periods;
  private final FlightRepository flights;
  private final AirportRepository airports;
  private final AircraftTypeRepository aircraftTypes;
  private final AssignmentRepository assignments;
  private final CrewMemberRepository crewMembers;
  private final RosterLocks locks;
  private final RuleValidationPort rules;
  private final OverlapExplainer overlaps;
  private final VersionBumper versions;
  private final AuditService audit;
  private final RosterProperties properties;
  private final ViolationViews violationViews;
  private final DutyProperties dutyProperties;

  public PairingService(
      RosterPairingRepository pairings,
      RosterPeriodRepository periods,
      FlightRepository flights,
      AirportRepository airports,
      AircraftTypeRepository aircraftTypes,
      AssignmentRepository assignments,
      CrewMemberRepository crewMembers,
      RosterLocks locks,
      RuleValidationPort rules,
      OverlapExplainer overlaps,
      VersionBumper versions,
      AuditService audit,
      RosterProperties properties,
      ViolationViews violationViews,
      DutyProperties dutyProperties) {
    this.pairings = pairings;
    this.periods = periods;
    this.flights = flights;
    this.airports = airports;
    this.aircraftTypes = aircraftTypes;
    this.assignments = assignments;
    this.crewMembers = crewMembers;
    this.locks = locks;
    this.rules = rules;
    this.overlaps = overlaps;
    this.versions = versions;
    this.audit = audit;
    this.properties = properties;
    this.violationViews = violationViews;
    this.dutyProperties = dutyProperties;
  }

  // ---- reads ----

  /**
   * {@code from}/{@code to} select pairings whose span overlaps {@code [from, to)}; {@code
   * unfilled} compares filled slots with the complement of the pairing's aircraft type.
   */
  @Transactional(readOnly = true)
  public PageResponse<PairingResponse> list(
      UUID periodId,
      Instant from,
      Instant to,
      Boolean unfilled,
      PageQuery page,
      CurrentUser caller) {
    if (from != null && to != null && to.isBefore(from)) {
      throw ApiException.invalid("to", "toBeforeFrom");
    }
    Specification<RosterPairing> spec = Specification.unrestricted();
    if (caller.isCrew()) {
      spec =
          spec.and(
              (root, query, cb) -> {
                Subquery<UUID> published = query.subquery(UUID.class);
                var period = published.from(RosterPeriod.class);
                published
                    .select(period.get("id"))
                    .where(cb.equal(period.get("status"), PeriodStatus.PUBLISHED));
                Subquery<UUID> own = query.subquery(UUID.class);
                var assignment = own.from(Assignment.class);
                own.select(assignment.get("pairingId"))
                    .where(cb.equal(assignment.get("crewMemberId"), caller.crewMemberId()));
                return cb.and(root.get("rosterPeriodId").in(published), root.get("id").in(own));
              });
    }
    if (periodId != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("rosterPeriodId"), periodId));
    }
    if (from != null) {
      spec = spec.and((root, q, cb) -> cb.greaterThan(root.get("spanEnd"), from));
    }
    if (to != null) {
      spec = spec.and((root, q, cb) -> cb.lessThan(root.get("spanStart"), to));
    }
    if (unfilled != null) {
      spec =
          spec.and(
              (root, query, cb) -> {
                Subquery<Long> filled = query.subquery(Long.class);
                var assignment = filled.from(Assignment.class);
                filled
                    .select(cb.count(assignment))
                    .where(cb.equal(assignment.get("pairingId"), root.get("id")));
                Subquery<Long> required = query.subquery(Long.class);
                var complement = required.from(AircraftTypeComplement.class);
                required
                    .select(cb.coalesce(cb.sumAsLong(complement.<Integer>get("requiredCount")), 0L))
                    .where(
                        cb.equal(
                            complement.get("aircraftType").get("id"), root.get("aircraftTypeId")));
                return unfilled
                    ? cb.lessThan(filled, required)
                    : cb.greaterThanOrEqualTo(filled, required);
              });
    }
    Page<RosterPairing> result =
        pairings.findAll(spec, page.toPageable(SORTS, Sort.by("spanStart")));
    Map<UUID, Integer> required = requiredSlots(result.getContent());
    Map<UUID, Integer> filled = filledSlots(result.getContent());
    return PageResponse.of(
        result,
        p ->
            toResponse(
                p,
                required.getOrDefault(p.getAircraftTypeId(), 0),
                filled.getOrDefault(p.getId(), 0)));
  }

  @Transactional(readOnly = true)
  public PairingDetailResponse get(UUID id, CurrentUser caller) {
    RosterPairing pairing = pairings.findById(id).orElseThrow(ApiException::notFound);
    if (caller.isCrew()) {
      RosterPeriod period = periods.findById(pairing.getRosterPeriodId()).orElseThrow();
      if (period.getStatus() != PeriodStatus.PUBLISHED
          || !assignments.existsByPairingIdAndCrewMemberId(id, caller.crewMemberId())) {
        throw ApiException.notFound();
      }
    }
    return detail(pairing);
  }

  // ---- writes ----

  @Transactional
  public PairingResponse create(PairingRequest request) {
    if (!periods.existsById(request.periodId())) {
      throw ApiException.invalid("periodId", "periodNotFound");
    }
    RosterPeriod period = locks.lockPeriod(request.periodId());
    RosterLocks.requireDraft(period);
    if (!airports.existsById(request.baseAirportId())) {
      throw ApiException.invalid("baseAirportId", "airportNotFound");
    }
    if (!aircraftTypes.existsById(request.aircraftTypeId())) {
      throw ApiException.invalid("aircraftTypeId", "aircraftTypeNotFound");
    }
    String code = request.code().trim();
    if (pairings.existsByRosterPeriodIdAndCode(period.getId(), code)) {
      throw ApiException.duplicate();
    }
    Map<UUID, Flight> legFlights = resolveFlights(period.getId(), null, request.legs());
    checkLegRules(request.baseAirportId(), request.aircraftTypeId(), request.legs(), legFlights);

    RosterPairing pairing =
        new RosterPairing(period.getId(), code, request.baseAirportId(), request.aircraftTypeId());
    applyLegs(pairing, request.legs(), legFlights);
    RosterPairing saved = pairings.saveAndFlush(pairing);
    PairingResponse response = toResponse(saved);
    audit.record(AuditAction.PAIRING_CREATED, saved.getId(), period.getId(), null, response);
    return response;
  }

  /**
   * Replaces every leg (PRD 13.4). Existing assignments take the new span; an overlap or an ERROR
   * from the rules for their crew cancels the change with PAIRING_INVALID and its violations.
   */
  @Transactional
  public PairingResponse replaceLegs(UUID id, long expectedVersion, List<LegRequest> legs) {
    RosterPairing pairing = pairings.findById(id).orElseThrow(ApiException::notFound);
    RosterPeriod period = locks.lockPeriod(pairing.getRosterPeriodId());
    RosterLocks.requireDraft(period);
    ETags.check(expectedVersion, pairing.getVersion());
    PairingResponse before = toResponse(pairing);

    Map<UUID, Flight> legFlights = resolveFlights(period.getId(), pairing.getId(), legs);
    checkLegRules(pairing.getBaseAirportId(), pairing.getAircraftTypeId(), legs, legFlights);

    List<Assignment> assigned = assignments.findByPairingIdOrderByPositionAscSlotNoAsc(id);
    locks.lockCrew(assigned.stream().map(Assignment::getCrewMemberId).toList());
    long versionBefore = pairing.getVersion();
    // Hibernate inserts before it deletes; clear first so leg numbers and flights are free again.
    pairing.clearLegs();
    versions.flush();
    applyLegs(pairing, legs, legFlights);
    assigned.forEach(a -> a.copySpan(pairing.getSpanStart(), pairing.getSpanEnd()));
    flushAssignmentSpans(
        pairing, assigned, () -> versions.bumpUnlessChanged(pairing, versionBefore));
    revalidate(pairing.getRosterPeriodId(), assigned);

    PairingResponse after = toResponse(pairing);
    audit.record(AuditAction.PAIRING_UPDATED, id, period.getId(), before, after);
    return after;
  }

  @Transactional
  public void delete(UUID id, long expectedVersion) {
    RosterPairing pairing = pairings.findById(id).orElseThrow(ApiException::notFound);
    RosterPeriod period = locks.lockPeriod(pairing.getRosterPeriodId());
    RosterLocks.requireDraft(period);
    ETags.check(expectedVersion, pairing.getVersion());
    if (assignments.existsByPairingId(id)) {
      throw ApiException.invalid("id", "pairingHasAssignments");
    }
    audit.record(AuditAction.PAIRING_DELETED, id, period.getId(), toResponse(pairing), null);
    pairings.delete(pairing);
    pairings.flush();
  }

  /**
   * Called by the flight service after a flight of a pairing changed (PRD 13.4 PUT /flights): the
   * pairing's span and the span copies of its assignments follow, then the leg rules and the crew
   * rules run again. Not audited separately; the request's audit row is FLIGHT_UPDATED.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void refreshAfterFlightChange(UUID flightId) {
    RosterPairing pairing = pairings.findByFlightId(flightId).orElse(null);
    if (pairing == null) {
      return;
    }
    List<LegRequest> legs =
        pairing.getLegs().stream()
            .map(l -> new LegRequest(l.getFlightId(), l.getDutyNo(), l.getLegNo()))
            .toList();
    Map<UUID, Flight> legFlights =
        flights.findByIdIn(legs.stream().map(LegRequest::flightId).toList()).stream()
            .collect(Collectors.toMap(Flight::getId, Function.identity()));
    checkLegRules(pairing.getBaseAirportId(), pairing.getAircraftTypeId(), legs, legFlights);
    List<Assignment> assigned =
        assignments.findByPairingIdOrderByPositionAscSlotNoAsc(pairing.getId());
    locks.lockCrew(assigned.stream().map(Assignment::getCrewMemberId).toList());
    setSpan(pairing, legs, legFlights);
    assigned.forEach(a -> a.copySpan(pairing.getSpanStart(), pairing.getSpanEnd()));
    flushAssignmentSpans(pairing, assigned, versions::flush);
    revalidate(pairing.getRosterPeriodId(), assigned);
  }

  // ---- candidates ----

  /**
   * Active crew of the position for one slot (PRD 13.4), each judged by a dry run of the rule
   * engine. Without {@code slotNo} the slot is the first empty one and a full position gives an
   * empty list; with it, a filled slot is judged as replacing its occupant, the same way as an
   * update of that assignment (ADR 0002 butir 84). Crew already on the pairing are left out. Order
   * (ADR 0002): eligible first; then crew with flight time limits by the smallest remaining time
   * over the 7-day, calendar month and calendar year windows at the end of the pairing, with the
   * pairing added, most remaining first; then by employee number.
   */
  @Transactional(readOnly = true)
  public List<CandidateResponse> candidates(UUID id, Position position, Integer slotNo) {
    RosterPairing pairing = pairings.findById(id).orElseThrow(ApiException::notFound);
    AircraftType type = aircraftTypes.findById(pairing.getAircraftTypeId()).orElseThrow();
    int required = type.complementByPosition().getOrDefault(position, 0);
    if (required == 0) {
      throw ApiException.invalid("position", "positionNotInComplement");
    }
    if (slotNo != null && slotNo > required) {
      throw ApiException.invalid("slotNo", "slotNoOutOfRange");
    }
    List<Assignment> assigned = assignments.findByPairingIdOrderByPositionAscSlotNoAsc(id);
    Map<Integer, UUID> taken = new HashMap<>();
    Set<UUID> onPairing = new HashSet<>();
    for (Assignment a : assigned) {
      onPairing.add(a.getCrewMemberId());
      if (a.getPosition() == position) {
        taken.put(a.getSlotNo(), a.getId());
      }
    }
    int slot;
    if (slotNo != null) {
      slot = slotNo;
    } else {
      slot = 1;
      while (slot <= required && taken.containsKey(slot)) {
        slot++;
      }
      if (slot > required) {
        return List.of();
      }
    }
    UUID replaced = taken.get(slot);
    List<CrewMember> crew =
        crewMembers
            .findByStatusAndPositionOrderByEmployeeNoAsc(CrewStatus.ACTIVE, position)
            .stream()
            .filter(c -> !onPairing.contains(c.getId()))
            .toList();
    List<CandidateCheck> checks =
        rules.candidates(
            pairing.getRosterPeriodId(),
            id,
            position,
            slot,
            replaced,
            crew.stream().map(CrewMember::getId).toList());
    List<Violation> tops = new ArrayList<>();
    List<Ranked> ranked = new ArrayList<>();
    for (int i = 0; i < crew.size(); i++) {
      CrewMember member = crew.get(i);
      CandidateCheck check = checks.get(i);
      List<Violation> found = check.violations();
      int errors = (int) found.stream().filter(v -> v.severity() == Severity.ERROR).count();
      Violation top =
          found.stream()
              .filter(v -> v.severity() == Severity.ERROR)
              .findFirst()
              .orElse(found.stream().findFirst().orElse(null));
      Duration remaining =
          check.usages().stream()
              .filter(u -> RANKED_LIMITS.contains(u.code()))
              .map(FlightTimeLimits.Usage::remaining)
              .min(Comparator.naturalOrder())
              .orElse(null);
      ranked.add(new Ranked(member, errors, found.size() - errors, top, remaining));
      if (top != null) {
        tops.add(top);
      }
    }
    Map<Violation, ViolationResponse> topViews = new HashMap<>();
    List<ViolationResponse> rendered = violationViews.of(tops);
    for (int i = 0; i < tops.size(); i++) {
      topViews.put(tops.get(i), rendered.get(i));
    }
    return ranked.stream()
        .sorted(CANDIDATE_ORDER)
        .map(
            r ->
                new CandidateResponse(
                    r.crew().getId(),
                    r.crew().getFullName(),
                    r.crew().getEmployeeNo(),
                    r.errors() == 0,
                    r.errors(),
                    r.warnings(),
                    r.top() == null ? null : topViews.get(r.top())))
        .toList();
  }

  /** Limits whose remaining time orders cockpit candidates (decision of 2026-12-21). */
  private static final Set<String> RANKED_LIMITS =
      Set.of("FLIGHT_TIME_7D", "FLIGHT_TIME_MONTH", "FLIGHT_TIME_YEAR");

  private record Ranked(
      CrewMember crew, int errors, int warnings, Violation top, Duration remaining) {}

  private static final Comparator<Ranked> CANDIDATE_ORDER =
      Comparator.comparing((Ranked r) -> r.errors() > 0)
          .thenComparing(
              Ranked::remaining, Comparator.nullsLast(Comparator.<Duration>reverseOrder()))
          .thenComparing(r -> r.crew().getEmployeeNo());

  // ---- shared by assignments ----

  /** Pairing that an assignment write targets; VALIDATION_FAILED when it is missing. */
  public RosterPairing findForAssignment(UUID pairingId) {
    return pairings
        .findById(pairingId)
        .orElseThrow(() -> ApiException.invalid("pairingId", "pairingNotFound"));
  }

  // ---- helpers ----

  /** Flights of the requested legs, with every field problem reported at once. */
  private Map<UUID, Flight> resolveFlights(UUID periodId, UUID pairingId, List<LegRequest> legs) {
    List<UUID> ids = legs.stream().map(LegRequest::flightId).toList();
    Map<UUID, Flight> found =
        flights.findByIdIn(ids).stream()
            .collect(Collectors.toMap(Flight::getId, Function.identity()));
    Map<UUID, UUID> pairingByFlight = new HashMap<>();
    for (Object[] row : pairings.findPairingIdsByFlightIds(ids)) {
      pairingByFlight.put((UUID) row[0], (UUID) row[1]);
    }
    List<IssueKey> issues = new ArrayList<>();
    Set<UUID> seen = new HashSet<>();
    boolean usedElsewhere = false;
    for (int i = 0; i < legs.size(); i++) {
      UUID flightId = legs.get(i).flightId();
      String field = "legs[" + i + "].flightId";
      Flight flight = found.get(flightId);
      if (!seen.add(flightId)) {
        issues.add(new IssueKey(field, "flightRepeated"));
      } else if (flight == null) {
        issues.add(new IssueKey(field, "flightNotFound"));
      } else if (!flight.getRosterPeriodId().equals(periodId)) {
        issues.add(new IssueKey(field, "flightInOtherPeriod"));
      } else if (flight.getStatus() != FlightStatus.SCHEDULED) {
        issues.add(new IssueKey(field, "flightNotScheduled"));
      } else {
        UUID owner = pairingByFlight.get(flightId);
        usedElsewhere |= owner != null && !owner.equals(pairingId);
      }
    }
    if (!issues.isEmpty()) {
      throw ApiException.withIssues(ErrorCode.VALIDATION_FAILED, issues);
    }
    if (usedElsewhere) {
      throw ApiException.duplicate();
    }
    return found;
  }

  /** PRD 7.4 rules 1 to 5 and the leg numbering; PAIRING_INVALID lists every broken rule. */
  private void checkLegRules(
      UUID baseAirportId, UUID aircraftTypeId, List<LegRequest> legs, Map<UUID, Flight> found) {
    List<PairingLegRules.LegDraft> drafts = new ArrayList<>();
    Map<Integer, Integer> indexByLegNo = new HashMap<>();
    for (int i = 0; i < legs.size(); i++) {
      LegRequest leg = legs.get(i);
      Flight flight = found.get(leg.flightId());
      indexByLegNo.putIfAbsent(leg.legNo(), i);
      drafts.add(
          new PairingLegRules.LegDraft(
              leg.legNo(),
              leg.dutyNo(),
              flight.getOriginId().toString(),
              flight.getDestinationId().toString(),
              flight.getAircraftTypeId(),
              flight.getSchedDeparture(),
              flight.getSchedArrival()));
    }
    List<PairingLegRules.Issue> broken =
        PairingLegRules.check(
            baseAirportId.toString(), aircraftTypeId, drafts, properties.pairing().limits());
    if (broken.isEmpty()) {
      return;
    }
    List<IssueKey> issues =
        broken.stream()
            .map(
                issue -> {
                  Integer index = indexByLegNo.get(issue.legNo());
                  String field = index == null ? "legs" : "legs[" + index + "]";
                  return new IssueKey(field, "pairing." + issue.code().name());
                })
            .toList();
    throw ApiException.withIssues(ErrorCode.PAIRING_INVALID, issues);
  }

  private static void applyLegs(
      RosterPairing pairing, List<LegRequest> legs, Map<UUID, Flight> found) {
    legs.stream()
        .sorted(Comparator.comparingInt(LegRequest::legNo))
        .forEach(l -> pairing.addLeg(l.flightId(), l.dutyNo(), l.legNo()));
    setSpan(pairing, legs, found);
  }

  /** Span = first departure to last arrival by leg number (PRD 7.4). */
  private static void setSpan(
      RosterPairing pairing, List<LegRequest> legs, Map<UUID, Flight> found) {
    List<LegRequest> ordered =
        legs.stream().sorted(Comparator.comparingInt(LegRequest::legNo)).toList();
    pairing.setSpan(
        found.get(ordered.getFirst().flightId()).getSchedDeparture(),
        found.get(ordered.getLast().flightId()).getSchedArrival());
  }

  /** Runs the flush; an overlap of a moved assignment becomes PAIRING_INVALID with violations. */
  private void flushAssignmentSpans(
      RosterPairing pairing, List<Assignment> assigned, Runnable flush) {
    try {
      flush.run();
    } catch (DataIntegrityViolationException e) {
      if (!Constraints.violated(e, OverlapExplainer.CONSTRAINT)) {
        throw e;
      }
      List<UUID> crew = assigned.stream().map(Assignment::getCrewMemberId).toList();
      List<Violation> found =
          OverlapExplainer.crewIn(e, crew)
              .map(
                  c ->
                      List.of(
                          overlaps.explain(
                              c, pairing.getId(), pairing.getSpanStart(), pairing.getSpanEnd())))
              .orElse(List.of());
      throw ApiException.withViolations(ErrorCode.PAIRING_INVALID, found);
    }
  }

  private void revalidate(UUID periodId, List<Assignment> assigned) {
    if (assigned.isEmpty()) {
      return;
    }
    List<ProposedAssignment> proposed =
        assigned.stream()
            .map(
                a ->
                    new ProposedAssignment(
                        a.getId(),
                        a.getPairingId(),
                        a.getCrewMemberId(),
                        a.getPosition(),
                        a.getSlotNo()))
            .toList();
    List<Violation> found =
        rules.validate(
            periodId,
            proposed,
            List.of(),
            assigned.stream().map(Assignment::getCrewMemberId).toList());
    List<Violation> errors = found.stream().filter(v -> v.severity() == Severity.ERROR).toList();
    if (!errors.isEmpty()) {
      throw ApiException.withViolations(ErrorCode.PAIRING_INVALID, errors);
    }
  }

  PairingResponse toResponse(RosterPairing pairing) {
    int required =
        aircraftTypes
            .findById(pairing.getAircraftTypeId())
            .map(t -> t.complementByPosition().values().stream().mapToInt(i -> i).sum())
            .orElse(0);
    int filled = filledSlots(List.of(pairing)).getOrDefault(pairing.getId(), 0);
    return toResponse(pairing, required, filled);
  }

  private static PairingResponse toResponse(RosterPairing p, int required, int filled) {
    return new PairingResponse(
        p.getId(),
        p.getRosterPeriodId(),
        p.getCode(),
        p.getBaseAirportId(),
        p.getAircraftTypeId(),
        p.getSpanStart(),
        p.getSpanEnd(),
        p.getStatus(),
        p.getLegs().stream()
            .map(l -> new LegItem(l.getFlightId(), l.getDutyNo(), l.getLegNo()))
            .toList(),
        required,
        filled,
        p.getVersion());
  }

  private Map<UUID, Integer> requiredSlots(Collection<RosterPairing> list) {
    Set<UUID> typeIds =
        list.stream().map(RosterPairing::getAircraftTypeId).collect(Collectors.toSet());
    Map<UUID, Integer> result = new HashMap<>();
    for (AircraftType type : aircraftTypes.findAllById(typeIds)) {
      result.put(
          type.getId(), type.complementByPosition().values().stream().mapToInt(i -> i).sum());
    }
    return result;
  }

  private Map<UUID, Integer> filledSlots(Collection<RosterPairing> list) {
    if (list.isEmpty()) {
      return Map.of();
    }
    Map<UUID, Integer> result = new HashMap<>();
    for (Object[] row :
        assignments.countByPairingIds(list.stream().map(RosterPairing::getId).toList())) {
      result.put((UUID) row[0], ((Number) row[1]).intValue());
    }
    return result;
  }

  private PairingDetailResponse detail(RosterPairing pairing) {
    List<PairingLeg> legs = pairing.getLegs();
    Map<UUID, Flight> legFlights =
        flights.findByIdIn(legs.stream().map(PairingLeg::getFlightId).toList()).stream()
            .collect(Collectors.toMap(Flight::getId, Function.identity()));
    Set<UUID> airportIds = new HashSet<>();
    airportIds.add(pairing.getBaseAirportId());
    legFlights
        .values()
        .forEach(
            f -> {
              airportIds.add(f.getOriginId());
              airportIds.add(f.getDestinationId());
            });
    Map<UUID, String> iata =
        airports.findAllById(airportIds).stream()
            .collect(Collectors.toMap(Airport::getId, Airport::getIataCode));
    AircraftType type = aircraftTypes.findById(pairing.getAircraftTypeId()).orElseThrow();

    List<LegDetail> legDetails = new ArrayList<>();
    List<Leg> ruleLegs = new ArrayList<>();
    for (PairingLeg leg : legs) {
      Flight f = legFlights.get(leg.getFlightId());
      legDetails.add(
          new LegDetail(
              leg.getLegNo(),
              leg.getDutyNo(),
              new FlightBrief(
                  f.getId(),
                  f.getFlightNo(),
                  iata.get(f.getOriginId()),
                  iata.get(f.getDestinationId()),
                  f.getSchedDeparture(),
                  f.getSchedArrival(),
                  f.getAircraftTypeId(),
                  f.getStatus())));
      ruleLegs.add(
          new Leg(
              f.getId(),
              f.getFlightNo(),
              iata.get(f.getOriginId()),
              iata.get(f.getDestinationId()),
              leg.getDutyNo(),
              leg.getLegNo(),
              f.getSchedDeparture(),
              f.getSchedArrival()));
    }
    Pairing rulePairing =
        new Pairing(
            pairing.getId(),
            pairing.getCode(),
            type.getId(),
            type.getCode(),
            pairing.getBaseAirportId(),
            ruleLegs);
    DutiesByGroup duties =
        new DutiesByGroup(
            duties(rulePairing, RoleGroup.COCKPIT), duties(rulePairing, RoleGroup.CABIN));

    List<ComplementSlot> complement =
        type.complementByPosition().entrySet().stream()
            .map(e -> new ComplementSlot(e.getKey(), e.getValue()))
            .toList();
    List<Assignment> assigned =
        assignments.findByPairingIdOrderByPositionAscSlotNoAsc(pairing.getId());
    Map<UUID, CrewMember> crew =
        crewMembers
            .findAllById(assigned.stream().map(Assignment::getCrewMemberId).toList())
            .stream()
            .collect(Collectors.toMap(CrewMember::getId, Function.identity()));
    List<AssignedCrew> assignedCrew =
        assigned.stream()
            .map(
                a ->
                    new AssignedCrew(
                        a.getId(),
                        a.getCrewMemberId(),
                        crew.get(a.getCrewMemberId()).getEmployeeNo(),
                        crew.get(a.getCrewMemberId()).getFullName(),
                        a.getPosition(),
                        a.getSlotNo(),
                        a.getVersion()))
            .toList();
    return new PairingDetailResponse(
        pairing.getId(),
        pairing.getRosterPeriodId(),
        pairing.getCode(),
        pairing.getBaseAirportId(),
        iata.get(pairing.getBaseAirportId()),
        type.getId(),
        type.getCode(),
        pairing.getSpanStart(),
        pairing.getSpanEnd(),
        pairing.getStatus(),
        legDetails,
        duties,
        complement,
        assignedCrew,
        pairing.getVersion());
  }

  private List<DutyView> duties(Pairing pairing, RoleGroup group) {
    return DutyCalculator.duties(pairing, group, dutyProperties.offsets(), null).stream()
        .map(PairingService::dutyView)
        .toList();
  }

  private static DutyView dutyView(Duty duty) {
    return new DutyView(
        duty.dutyNo(),
        duty.report(),
        duty.release(),
        duty.fdp().toMinutes(),
        duty.flightTime().toMinutes(),
        duty.legs().stream().map(Leg::legNo).toList());
  }
}
