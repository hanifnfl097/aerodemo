package com.aerodemo.roster.api.swap;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.Constraints;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.error.ViolationViews;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.idempotency.IdempotencyService;
import com.aerodemo.roster.api.idempotency.IdempotencyService.Outcome;
import com.aerodemo.roster.api.notification.NotificationService;
import com.aerodemo.roster.api.period.RosterLocks;
import com.aerodemo.roster.api.swap.SwapDtos.ApproveRequest;
import com.aerodemo.roster.api.swap.SwapDtos.RejectRequest;
import com.aerodemo.roster.api.swap.SwapDtos.SwapAssignmentSummary;
import com.aerodemo.roster.api.swap.SwapDtos.SwapCreateRequest;
import com.aerodemo.roster.api.swap.SwapDtos.SwapOptionAssignment;
import com.aerodemo.roster.api.swap.SwapDtos.SwapOptionCandidate;
import com.aerodemo.roster.api.swap.SwapDtos.SwapOptionsResponse;
import com.aerodemo.roster.api.swap.SwapDtos.SwapParty;
import com.aerodemo.roster.api.swap.SwapDtos.SwapResponse;
import com.aerodemo.roster.api.validation.RuleValidationPort;
import com.aerodemo.roster.api.validation.RuleValidationPort.ProposedAssignment;
import com.aerodemo.roster.persistence.assignment.Assignment;
import com.aerodemo.roster.persistence.assignment.AssignmentRepository;
import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.crew.CrewStatus;
import com.aerodemo.roster.persistence.request.SwapRequest;
import com.aerodemo.roster.persistence.request.SwapRequestRepository;
import com.aerodemo.roster.persistence.request.SwapStatus;
import com.aerodemo.roster.persistence.roster.PairingStatus;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.roster.RosterPairing;
import com.aerodemo.roster.persistence.roster.RosterPairingRepository;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Swap requests of PRD 13.9: the requester offers one of their assignments to a colleague of the
 * same position, optionally taking one of the colleague's in return. The target answers, then a
 * scheduler decides; the rule engine checks the roster after the swap both when the request is made
 * and when it is approved.
 */
@Service
public class SwapService {

  static final String PATH = "/api/v1/swap-requests";

  /** {@code actor_username} of entries written by scheduled jobs. */
  static final String SYSTEM_ACTOR = "system";

  private static final String OPEN_INDEX = "ux_swap_requests_open_assignment";
  private static final Map<String, String> SORTS =
      Map.of("createdAt", "createdAt", "expiresAt", "expiresAt", "status", "status");

  /** Texts of SWAP_DECIDED (messages_id.properties). */
  enum Decision {
    APPROVED,
    REJECTED,
    DECLINED,
    CANCELLED,
    EXPIRED
  }

  private final SwapRequestRepository swaps;
  private final AssignmentRepository assignments;
  private final CrewMemberRepository crewMembers;
  private final RosterPairingRepository pairings;
  private final RosterPeriodRepository periods;
  private final RosterLocks locks;
  private final RuleValidationPort rules;
  private final ViolationViews violationViews;
  private final IdempotencyService idempotency;
  private final AuditService audit;
  private final NotificationService notifications;
  private final RosterProperties properties;
  private final EntityManager entityManager;
  private final JsonMapper json;
  private final Clock clock;

  public SwapService(
      SwapRequestRepository swaps,
      AssignmentRepository assignments,
      CrewMemberRepository crewMembers,
      RosterPairingRepository pairings,
      RosterPeriodRepository periods,
      RosterLocks locks,
      RuleValidationPort rules,
      ViolationViews violationViews,
      IdempotencyService idempotency,
      AuditService audit,
      NotificationService notifications,
      RosterProperties properties,
      EntityManager entityManager,
      JsonMapper json,
      Clock clock) {
    this.swaps = swaps;
    this.assignments = assignments;
    this.crewMembers = crewMembers;
    this.pairings = pairings;
    this.periods = periods;
    this.locks = locks;
    this.rules = rules;
    this.violationViews = violationViews;
    this.idempotency = idempotency;
    this.audit = audit;
    this.notifications = notifications;
    this.properties = properties;
    this.entityManager = entityManager;
    this.json = json;
    this.clock = clock;
  }

  // ---- create ----

  @Transactional
  public Outcome<SwapResponse> create(SwapCreateRequest request, String idempotencyKey) {
    CurrentUser caller = CurrentUser.get();
    return idempotency.execute(
        caller.id(),
        idempotencyKey,
        "POST",
        PATH,
        request,
        HttpStatus.CREATED.value(),
        SwapResponse.class,
        () -> doCreate(request, caller));
  }

  private SwapResponse doCreate(SwapCreateRequest request, CurrentUser caller) {
    UUID requesterId = caller.crewMemberId();
    Assignment requested =
        requireAssignment("requesterAssignmentId", request.requesterAssignmentId());
    if (!requested.getCrewMemberId().equals(requesterId)) {
      throw ApiException.invalid("requesterAssignmentId", "notOwnAssignment");
    }
    CrewMember target =
        crewMembers
            .findById(request.targetCrewMemberId())
            .orElseThrow(() -> ApiException.invalid("targetCrewMemberId", "crewMemberNotFound"));
    if (target.getId().equals(requesterId)) {
      throw ApiException.invalid("targetCrewMemberId", "swapWithSelf");
    }
    if (target.getStatus() != CrewStatus.ACTIVE) {
      throw ApiException.invalid("targetCrewMemberId", "crewMemberInactive");
    }
    if (target.getPosition() != requested.getPosition()) {
      throw ApiException.invalid("targetCrewMemberId", "positionMismatch");
    }
    Assignment counter = null;
    if (request.counterAssignmentId() != null) {
      counter = requireAssignment("counterAssignmentId", request.counterAssignmentId());
      if (!counter.getCrewMemberId().equals(target.getId())) {
        throw ApiException.invalid("counterAssignmentId", "notTargetAssignment");
      }
      if (counter.getPosition() != requested.getPosition()) {
        throw ApiException.invalid("counterAssignmentId", "positionMismatch");
      }
    }
    List<RosterPeriod> periods = lockPublishedPeriods(requested, counter);
    Instant firstDeparture = firstDeparture(requested, counter);
    Instant now = clock.instant();
    if (firstDeparture.isBefore(now.plus(properties.swap().minNotice()))) {
      throw ApiException.invalid("requesterAssignmentId", "swapNoticeTooShort");
    }
    locks.lockCrew(List.of(requesterId, target.getId()));

    List<Violation> found = dryRun(periods, requested, counter, requesterId, target.getId());
    List<Violation> errors = errorsOf(found, requested, counter);
    if (!errors.isEmpty()) {
      throw ApiException.withViolations(ErrorCode.SWAP_ILLEGAL, errors);
    }
    Instant expiresAt =
        min(
            firstDeparture.minus(properties.swap().minNotice()),
            now.plus(properties.swap().maxPending()));
    ObjectNode snapshot = json.createObjectNode();
    snapshot.set("atRequest", check(found, requested, counter));
    SwapRequest saved;
    try {
      saved =
          swaps.saveAndFlush(
              new SwapRequest(
                  requested.getId(),
                  requesterId,
                  target.getId(),
                  counter == null ? null : counter.getId(),
                  blankToNull(request.reason()),
                  json.writeValueAsString(snapshot),
                  expiresAt));
    } catch (DataIntegrityViolationException e) {
      if (Constraints.violated(e, OPEN_INDEX)) {
        throw ApiException.duplicate();
      }
      throw e;
    }
    audit.record(
        AuditAction.SWAP_REQUESTED,
        saved.getId(),
        requestedPeriod(requested),
        null,
        response(saved, null, null, null, null));
    notifications.swapRequestedToTarget(
        target.getId(), pairingOf(requested), requested.getPosition(), saved.getId());
    return view(saved);
  }

  // ---- reads ----

  /** Crew members see the requests they are part of; schedulers see all (PRD 13.9). */
  @Transactional(readOnly = true)
  public PageResponse<SwapResponse> list(SwapStatus status, PageQuery page) {
    CurrentUser caller = CurrentUser.get();
    Specification<SwapRequest> spec = Specification.unrestricted();
    if (caller.isCrew()) {
      UUID me = caller.crewMemberId();
      spec =
          spec.and(
              (root, q, cb) ->
                  cb.or(
                      cb.equal(root.get("requesterCrewMemberId"), me),
                      cb.equal(root.get("targetCrewMemberId"), me)));
    }
    if (status != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
    }
    var found =
        swaps.findAll(spec, page.toPageable(SORTS, Sort.by(Sort.Direction.DESC, "createdAt")));
    Map<UUID, SwapResponse> byId =
        views(found.getContent()).stream()
            .collect(Collectors.toMap(SwapResponse::id, Function.identity()));
    return PageResponse.of(found, s -> byId.get(s.getId()));
  }

  /**
   * What the caller may choose from when asking to swap one of their assignments (v1.1.0): active
   * colleagues of the same position, with their assignments in the same period that depart late
   * enough to be taken in return. Only own assignments in a PUBLISHED period; no rule is evaluated.
   */
  @Transactional(readOnly = true)
  public SwapOptionsResponse options(UUID assignmentId) {
    UUID me = CurrentUser.get().crewMemberId();
    Assignment own =
        assignments
            .findById(assignmentId)
            .filter(a -> a.getCrewMemberId().equals(me))
            .orElseThrow(ApiException::notFound);
    RosterPairing pairing = pairingOf(own);
    RosterPeriod period = periods.findById(pairing.getRosterPeriodId()).orElseThrow();
    if (period.getStatus() != PeriodStatus.PUBLISHED) {
      throw ApiException.periodNotEditable();
    }
    Instant earliest = clock.instant().plus(properties.swap().minNotice());
    List<CrewMember> colleagues =
        crewMembers
            .findByStatusAndPositionOrderByEmployeeNoAsc(CrewStatus.ACTIVE, own.getPosition())
            .stream()
            .filter(c -> !c.getId().equals(me))
            .toList();
    Set<UUID> colleagueIds = colleagues.stream().map(CrewMember::getId).collect(Collectors.toSet());
    Map<UUID, RosterPairing> activePairings =
        byId(
            pairings.findAllById(pairings.findIdsByRosterPeriodId(period.getId())).stream()
                .filter(p -> p.getStatus() == PairingStatus.ACTIVE)
                .toList(),
            RosterPairing::getId);
    Map<UUID, List<SwapOptionAssignment>> takeable =
        assignments.findByPairingIdIn(activePairings.keySet()).stream()
            .filter(a -> colleagueIds.contains(a.getCrewMemberId()))
            .filter(a -> a.getPosition() == own.getPosition())
            .filter(a -> !a.getSpanStart().isBefore(earliest))
            .sorted((x, y) -> x.getSpanStart().compareTo(y.getSpanStart()))
            .collect(
                Collectors.groupingBy(
                    Assignment::getCrewMemberId,
                    Collectors.mapping(
                        a ->
                            new SwapOptionAssignment(
                                a.getId(),
                                a.getPairingId(),
                                activePairings.get(a.getPairingId()).getCode(),
                                a.getSpanStart(),
                                a.getSpanEnd()),
                        Collectors.toList())));
    return new SwapOptionsResponse(
        own.getId(),
        own.getPosition(),
        !own.getSpanStart().isBefore(earliest),
        colleagues.stream()
            .map(
                c ->
                    new SwapOptionCandidate(
                        c.getId(),
                        c.getEmployeeNo(),
                        c.getFullName(),
                        takeable.getOrDefault(c.getId(), List.of())))
            .toList());
  }

  @Transactional(readOnly = true)
  public SwapResponse get(UUID id) {
    return view(findVisible(id, CurrentUser.get()));
  }

  // ---- crew transitions ----

  /** The target agrees: PENDING_PEER to PENDING_SCHEDULER; every scheduler is told. */
  @Transactional
  public SwapResponse accept(UUID id, long expectedVersion) {
    CurrentUser caller = CurrentUser.get();
    SwapRequest swap = findVisible(id, caller);
    requireParty(swap.getTargetCrewMemberId(), caller);
    ETags.check(expectedVersion, swap.getVersion());
    requireOpen(swap, SwapStatus.PENDING_PEER);
    Map<String, Object> before = auditState(swap);
    swap.moveTo(SwapStatus.PENDING_SCHEDULER, caller.id(), clock.instant(), null);
    SwapRequest saved = swaps.saveAndFlush(swap);
    Assignment requested = assignments.findById(saved.getRequesterAssignmentId()).orElseThrow();
    audit.record(
        AuditAction.SWAP_ACCEPTED, id, requestedPeriod(requested), before, auditState(saved));
    notifications.swapRequestedToSchedulers(pairingOf(requested), requested.getPosition(), id);
    return view(saved);
  }

  /** The target refuses: PENDING_PEER to REJECTED. */
  @Transactional
  public SwapResponse decline(UUID id, long expectedVersion) {
    CurrentUser caller = CurrentUser.get();
    SwapRequest swap = findVisible(id, caller);
    requireParty(swap.getTargetCrewMemberId(), caller);
    ETags.check(expectedVersion, swap.getVersion());
    requireOpen(swap, SwapStatus.PENDING_PEER);
    return close(
        swap, SwapStatus.REJECTED, caller.id(), null, AuditAction.SWAP_DECLINED, Decision.DECLINED);
  }

  /** The requester withdraws while either answer is pending. */
  @Transactional
  public SwapResponse cancel(UUID id, long expectedVersion) {
    CurrentUser caller = CurrentUser.get();
    SwapRequest swap = findVisible(id, caller);
    requireParty(swap.getRequesterCrewMemberId(), caller);
    ETags.check(expectedVersion, swap.getVersion());
    if (!swap.getStatus().isOpen()) {
      throw ApiException.stateTransitionInvalid();
    }
    return close(
        swap, SwapStatus.CANCELLED, null, null, AuditAction.SWAP_CANCELLED, Decision.CANCELLED);
  }

  // ---- scheduler decisions ----

  /**
   * PRD 13.9 approve: re-validates on current data under the period and crew locks, then swaps the
   * crew members in one transaction with the overlap constraint deferred, so two overlapping
   * pairings can change hands.
   */
  @Transactional
  public SwapResponse approve(UUID id, long expectedVersion, ApproveRequest request) {
    SwapRequest swap = swaps.findById(id).orElseThrow(ApiException::notFound);
    ETags.check(expectedVersion, swap.getVersion());
    requireOpen(swap, SwapStatus.PENDING_SCHEDULER);
    Assignment requested = assignments.findById(swap.getRequesterAssignmentId()).orElseThrow();
    Assignment counter =
        swap.getCounterAssignmentId() == null
            ? null
            : assignments.findById(swap.getCounterAssignmentId()).orElseThrow();
    List<RosterPeriod> periods = lockPublishedPeriods(requested, counter);
    UUID requesterId = swap.getRequesterCrewMemberId();
    UUID targetId = swap.getTargetCrewMemberId();
    locks.lockCrew(List.of(requesterId, targetId));
    // The roster moved on since the request: the assignments no longer belong to its parties.
    if (!requested.getCrewMemberId().equals(requesterId)
        || (counter != null && !counter.getCrewMemberId().equals(targetId))) {
      throw ApiException.withViolations(ErrorCode.SWAP_ILLEGAL, List.of());
    }
    List<Violation> found = dryRun(periods, requested, counter, requesterId, targetId);
    List<Violation> errors = errorsOf(found, requested, counter);
    if (!errors.isEmpty()) {
      throw ApiException.withViolations(ErrorCode.SWAP_ILLEGAL, errors);
    }

    Map<String, Object> before = auditState(swap);
    before.put("assignments", assignmentCrew(requested, counter));
    entityManager.flush();
    entityManager
        .createNativeQuery("SET CONSTRAINTS ex_assignment_no_overlap DEFERRED")
        .executeUpdate();
    requested.swapTo(targetId);
    if (counter != null) {
      counter.swapTo(requesterId);
    }
    assignments.flush();

    ObjectNode snapshot = snapshotOf(swap);
    snapshot.set("atDecision", check(found, requested, counter));
    swap.replaceValidationSnapshot(json.writeValueAsString(snapshot));
    String note = request == null ? null : blankToNull(request.note());
    swap.moveTo(SwapStatus.APPROVED, CurrentUser.get().id(), clock.instant(), note);
    SwapRequest saved = swaps.saveAndFlush(swap);
    Map<String, Object> after = auditState(saved);
    after.put("assignments", assignmentCrew(requested, counter));
    audit.record(AuditAction.SWAP_APPROVED, id, requestedPeriod(requested), before, after);
    notifications.swapDecided(
        Decision.APPROVED.name(),
        List.of(requesterId, targetId),
        pairingOf(requested),
        requested.getPosition(),
        id);
    return view(saved);
  }

  @Transactional
  public SwapResponse reject(UUID id, long expectedVersion, RejectRequest request) {
    SwapRequest swap = swaps.findById(id).orElseThrow(ApiException::notFound);
    ETags.check(expectedVersion, swap.getVersion());
    requireOpen(swap, SwapStatus.PENDING_SCHEDULER);
    return close(
        swap,
        SwapStatus.REJECTED,
        CurrentUser.get().id(),
        request.note().trim(),
        AuditAction.SWAP_REJECTED,
        Decision.REJECTED);
  }

  /**
   * Swap-expiry job (PRD 18.3): open requests past their deadline become EXPIRED, each audited and
   * notified. Runs inside the job's transaction.
   *
   * @return how many expired
   */
  @Transactional
  public int expireDue() {
    Instant now = clock.instant();
    List<SwapRequest> due =
        swaps.findByStatusInAndExpiresAtLessThanEqualOrderByExpiresAt(
            List.of(SwapStatus.PENDING_PEER, SwapStatus.PENDING_SCHEDULER), now);
    for (SwapRequest swap : due) {
      Map<String, Object> before = auditState(swap);
      swap.moveTo(SwapStatus.EXPIRED, null, now, null);
      SwapRequest saved = swaps.saveAndFlush(swap);
      Assignment requested = assignments.findById(saved.getRequesterAssignmentId()).orElseThrow();
      audit.recordAs(
          null,
          SYSTEM_ACTOR,
          null,
          AuditAction.SWAP_EXPIRED,
          saved.getId(),
          requestedPeriod(requested),
          before,
          auditState(saved));
      notifications.swapDecided(
          Decision.EXPIRED.name(),
          List.of(saved.getRequesterCrewMemberId(), saved.getTargetCrewMemberId()),
          pairingOf(requested),
          requested.getPosition(),
          saved.getId());
    }
    return due.size();
  }

  // ---- helpers ----

  private SwapResponse close(
      SwapRequest swap,
      SwapStatus target,
      UUID by,
      String note,
      AuditAction action,
      Decision outcome) {
    Map<String, Object> before = auditState(swap);
    swap.moveTo(target, by, clock.instant(), note);
    SwapRequest saved = swaps.saveAndFlush(swap);
    Assignment requested = assignments.findById(saved.getRequesterAssignmentId()).orElseThrow();
    audit.record(action, saved.getId(), requestedPeriod(requested), before, auditState(saved));
    notifications.swapDecided(
        outcome.name(),
        List.of(saved.getRequesterCrewMemberId(), saved.getTargetCrewMemberId()),
        pairingOf(requested),
        requested.getPosition(),
        saved.getId());
    return view(saved);
  }

  /** The roster after the swap, checked per period involved (PRD 13.9 dry run). */
  private List<Violation> dryRun(
      List<RosterPeriod> periods,
      Assignment requested,
      Assignment counter,
      UUID requesterId,
      UUID targetId) {
    List<ProposedAssignment> proposed = new ArrayList<>();
    proposed.add(
        new ProposedAssignment(
            requested.getId(),
            requested.getPairingId(),
            targetId,
            requested.getPosition(),
            requested.getSlotNo()));
    if (counter != null) {
      proposed.add(
          new ProposedAssignment(
              counter.getId(),
              counter.getPairingId(),
              requesterId,
              counter.getPosition(),
              counter.getSlotNo()));
    }
    Map<String, Violation> unique = new LinkedHashMap<>();
    for (RosterPeriod period : periods) {
      for (Violation v :
          rules.validateSwap(period.getId(), proposed, List.of(requesterId, targetId))) {
        unique.putIfAbsent(
            v.code() + "|" + v.crewId() + "|" + v.assignmentIds() + "|" + v.windowStart(), v);
      }
    }
    return List.copyOf(unique.values());
  }

  /** ERRORs the swap is part of; problems elsewhere in the roster do not block it. */
  private static List<Violation> errorsOf(
      List<Violation> found, Assignment requested, Assignment counter) {
    return found.stream()
        .filter(v -> v.severity() == Severity.ERROR)
        .filter(
            v ->
                v.assignmentIds().contains(requested.getId())
                    || (counter != null && v.assignmentIds().contains(counter.getId())))
        .toList();
  }

  private JsonNode check(List<Violation> found, Assignment requested, Assignment counter) {
    List<Violation> relevant =
        found.stream()
            .filter(
                v ->
                    v.assignmentIds().contains(requested.getId())
                        || (counter != null && v.assignmentIds().contains(counter.getId())))
            .toList();
    ObjectNode node = json.createObjectNode();
    node.put("checkedAt", clock.instant().toString());
    node.put("errors", relevant.stream().filter(v -> v.severity() == Severity.ERROR).count());
    node.put("warnings", relevant.stream().filter(v -> v.severity() == Severity.WARNING).count());
    node.set("violations", json.valueToTree(violationViews.of(relevant)));
    return node;
  }

  /** Shared locks on the periods involved, which must all be PUBLISHED (PRD 13.9). */
  private List<RosterPeriod> lockPublishedPeriods(Assignment requested, Assignment counter) {
    Set<UUID> ids = new LinkedHashSet<>();
    ids.add(requestedPeriod(requested));
    if (counter != null) {
      ids.add(requestedPeriod(counter));
    }
    List<RosterPeriod> periods = ids.stream().sorted().map(locks::lockPeriod).toList();
    if (periods.stream().anyMatch(p -> p.getStatus() != PeriodStatus.PUBLISHED)) {
      throw ApiException.periodNotEditable();
    }
    return periods;
  }

  private Instant firstDeparture(Assignment requested, Assignment counter) {
    Instant first = requested.getSpanStart();
    return counter == null ? first : min(first, counter.getSpanStart());
  }

  private UUID requestedPeriod(Assignment assignment) {
    return pairingOf(assignment).getRosterPeriodId();
  }

  private RosterPairing pairingOf(Assignment assignment) {
    return pairings.findById(assignment.getPairingId()).orElseThrow();
  }

  private Assignment requireAssignment(String field, UUID id) {
    return assignments
        .findById(id)
        .orElseThrow(() -> ApiException.invalid(field, "assignmentNotFound"));
  }

  /** Open in {@code status} and not past its deadline; the expiry job may not have run yet. */
  private void requireOpen(SwapRequest swap, SwapStatus status) {
    if (swap.getStatus() != status || !clock.instant().isBefore(swap.getExpiresAt())) {
      throw ApiException.stateTransitionInvalid();
    }
  }

  /**
   * The other party may see the request but not act for this one (PRD 14: 403 at endpoint level).
   */
  private static void requireParty(UUID crewMemberId, CurrentUser caller) {
    if (!crewMemberId.equals(caller.crewMemberId())) {
      throw ApiException.of(ErrorCode.FORBIDDEN);
    }
  }

  /** Crew members who are not a party get NOT_FOUND (PRD 14). */
  private SwapRequest findVisible(UUID id, CurrentUser caller) {
    SwapRequest swap = swaps.findById(id).orElseThrow(ApiException::notFound);
    if (caller.isCrew()
        && !caller.crewMemberId().equals(swap.getRequesterCrewMemberId())
        && !caller.crewMemberId().equals(swap.getTargetCrewMemberId())) {
      throw ApiException.notFound();
    }
    return swap;
  }

  private ObjectNode snapshotOf(SwapRequest swap) {
    if (swap.getValidationSnapshot() == null) {
      return json.createObjectNode();
    }
    return (ObjectNode) json.readTree(swap.getValidationSnapshot());
  }

  private static Map<String, Object> assignmentCrew(Assignment requested, Assignment counter) {
    Map<String, Object> crew = new LinkedHashMap<>();
    crew.put(requested.getId().toString(), requested.getCrewMemberId());
    if (counter != null) {
      crew.put(counter.getId().toString(), counter.getCrewMemberId());
    }
    return crew;
  }

  private static Map<String, Object> auditState(SwapRequest swap) {
    Map<String, Object> state = new LinkedHashMap<>();
    state.put("status", swap.getStatus().name());
    if (swap.getDecisionNote() != null) {
      state.put("decisionNote", swap.getDecisionNote());
    }
    return state;
  }

  private SwapResponse view(SwapRequest s) {
    return views(List.of(s)).get(0);
  }

  /** Responses with parties and assignment summaries, in three batch loads (v1.1.0). */
  private List<SwapResponse> views(List<SwapRequest> list) {
    Set<UUID> crewIds = new HashSet<>();
    Set<UUID> assignmentIds = new HashSet<>();
    for (SwapRequest s : list) {
      crewIds.add(s.getRequesterCrewMemberId());
      crewIds.add(s.getTargetCrewMemberId());
      assignmentIds.add(s.getRequesterAssignmentId());
      if (s.getCounterAssignmentId() != null) {
        assignmentIds.add(s.getCounterAssignmentId());
      }
    }
    Map<UUID, CrewMember> crew = byId(crewMembers.findAllById(crewIds), CrewMember::getId);
    Map<UUID, Assignment> held = byId(assignments.findAllById(assignmentIds), Assignment::getId);
    Map<UUID, RosterPairing> pairingById =
        byId(
            pairings.findAllById(
                held.values().stream().map(Assignment::getPairingId).collect(Collectors.toSet())),
            RosterPairing::getId);
    Function<UUID, SwapParty> party =
        id -> {
          CrewMember c = crew.get(id);
          return c == null ? null : new SwapParty(c.getId(), c.getEmployeeNo(), c.getFullName());
        };
    Function<UUID, SwapAssignmentSummary> summary =
        id -> {
          Assignment a = id == null ? null : held.get(id);
          if (a == null) {
            return null;
          }
          RosterPairing p = pairingById.get(a.getPairingId());
          return new SwapAssignmentSummary(
              a.getId(),
              a.getPairingId(),
              p == null ? null : p.getCode(),
              a.getPosition(),
              a.getSpanStart(),
              a.getSpanEnd());
        };
    return list.stream()
        .map(
            s ->
                response(
                    s,
                    party.apply(s.getRequesterCrewMemberId()),
                    party.apply(s.getTargetCrewMemberId()),
                    summary.apply(s.getRequesterAssignmentId()),
                    summary.apply(s.getCounterAssignmentId())))
        .toList();
  }

  private static <T> Map<UUID, T> byId(Collection<T> items, Function<T, UUID> id) {
    return items.stream().collect(Collectors.toMap(id, Function.identity()));
  }

  private SwapResponse response(
      SwapRequest s,
      SwapParty requester,
      SwapParty target,
      SwapAssignmentSummary requesterAssignment,
      SwapAssignmentSummary counterAssignment) {
    return new SwapResponse(
        s.getId(),
        s.getRequesterCrewMemberId(),
        s.getRequesterAssignmentId(),
        s.getTargetCrewMemberId(),
        s.getCounterAssignmentId(),
        s.getStatus(),
        s.getReason(),
        s.getValidationSnapshot() == null ? null : json.readTree(s.getValidationSnapshot()),
        s.getExpiresAt(),
        s.getDecidedBy(),
        s.getDecidedAt(),
        s.getDecisionNote(),
        s.getCreatedAt(),
        s.getVersion(),
        requester,
        target,
        requesterAssignment,
        counterAssignment);
  }

  private static Instant min(Instant a, Instant b) {
    return a.isBefore(b) ? a : b;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
