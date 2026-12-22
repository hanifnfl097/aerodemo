package com.aerodemo.roster.api.assignment;

import com.aerodemo.roster.api.assignment.AssignmentDtos.AssignmentRequest;
import com.aerodemo.roster.api.assignment.AssignmentDtos.AssignmentResponse;
import com.aerodemo.roster.api.assignment.AssignmentDtos.AssignmentUpdateRequest;
import com.aerodemo.roster.api.assignment.AssignmentDtos.AuditView;
import com.aerodemo.roster.api.assignment.AssignmentDtos.ValidationResult;
import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.Constraints;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.error.ViolationResponse;
import com.aerodemo.roster.api.common.error.ViolationViews;
import com.aerodemo.roster.api.common.metrics.RosterMetrics;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.idempotency.IdempotencyService;
import com.aerodemo.roster.api.idempotency.IdempotencyService.Outcome;
import com.aerodemo.roster.api.notification.NotificationService;
import com.aerodemo.roster.api.notification.NotificationService.Change;
import com.aerodemo.roster.api.pairing.OverlapExplainer;
import com.aerodemo.roster.api.pairing.PairingService;
import com.aerodemo.roster.api.period.RosterLocks;
import com.aerodemo.roster.api.validation.RuleValidationPort;
import com.aerodemo.roster.api.validation.RuleValidationPort.ProposedAssignment;
import com.aerodemo.roster.persistence.assignment.Assignment;
import com.aerodemo.roster.persistence.assignment.AssignmentRepository;
import com.aerodemo.roster.persistence.assignment.AssignmentSource;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.reference.AircraftTypeRepository;
import com.aerodemo.roster.persistence.request.SwapRequestRepository;
import com.aerodemo.roster.persistence.request.SwapStatus;
import com.aerodemo.roster.persistence.roster.PairingStatus;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.roster.RosterPairing;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import jakarta.persistence.criteria.Subquery;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manual assignments (PRD 13.5). Every write takes the shared period lock and the involved crew
 * rows' exclusive locks (PRD 15.1) before the rules run, so two writers for the same crew member
 * are serialised and the database constraints stay a last fence.
 */
@Service
public class AssignmentService {

  static final String PATH = "/api/v1/assignments";

  static final Map<String, String> SORTS =
      Map.of("spanStart", "spanStart", "position", "position", "slotNo", "slotNo");

  private static final String SLOT_CONSTRAINT = "uq_assignment_slot";
  private static final String CREW_PAIRING_CONSTRAINT = "uq_assignment_crew_pairing";

  private final AssignmentRepository assignments;
  private final CrewMemberRepository crewMembers;
  private final AircraftTypeRepository aircraftTypes;
  private final PairingService pairings;
  private final RosterLocks locks;
  private final RuleValidationPort rules;
  private final OverlapExplainer overlaps;
  private final IdempotencyService idempotency;
  private final AuditService audit;
  private final ViolationViews violationViews;
  private final NotificationService notifications;
  private final SwapRequestRepository swaps;
  private final RosterMetrics metrics;

  public AssignmentService(
      AssignmentRepository assignments,
      CrewMemberRepository crewMembers,
      AircraftTypeRepository aircraftTypes,
      PairingService pairings,
      RosterLocks locks,
      RuleValidationPort rules,
      OverlapExplainer overlaps,
      IdempotencyService idempotency,
      AuditService audit,
      ViolationViews violationViews,
      NotificationService notifications,
      SwapRequestRepository swaps,
      RosterMetrics metrics) {
    this.assignments = assignments;
    this.crewMembers = crewMembers;
    this.aircraftTypes = aircraftTypes;
    this.pairings = pairings;
    this.locks = locks;
    this.rules = rules;
    this.overlaps = overlaps;
    this.idempotency = idempotency;
    this.audit = audit;
    this.violationViews = violationViews;
    this.notifications = notifications;
    this.swaps = swaps;
    this.metrics = metrics;
  }

  /** {@code from}/{@code to} select assignments whose span overlaps {@code [from, to)}. */
  @Transactional(readOnly = true)
  public PageResponse<AssignmentResponse> list(
      UUID periodId, UUID pairingId, UUID crewMemberId, Instant from, Instant to, PageQuery page) {
    if (from != null && to != null && to.isBefore(from)) {
      throw ApiException.invalid("to", "toBeforeFrom");
    }
    Specification<Assignment> spec = Specification.unrestricted();
    if (periodId != null) {
      spec =
          spec.and(
              (root, query, cb) -> {
                Subquery<UUID> inPeriod = query.subquery(UUID.class);
                var pairing = inPeriod.from(RosterPairing.class);
                inPeriod
                    .select(pairing.get("id"))
                    .where(cb.equal(pairing.get("rosterPeriodId"), periodId));
                return root.get("pairingId").in(inPeriod);
              });
    }
    if (pairingId != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("pairingId"), pairingId));
    }
    if (crewMemberId != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("crewMemberId"), crewMemberId));
    }
    if (from != null) {
      spec = spec.and((root, q, cb) -> cb.greaterThan(root.get("spanEnd"), from));
    }
    if (to != null) {
      spec = spec.and((root, q, cb) -> cb.lessThan(root.get("spanStart"), to));
    }
    return PageResponse.of(
        assignments.findAll(spec, page.toPageable(SORTS, Sort.by("spanStart"))),
        a -> AssignmentResponse.of(a, List.of()));
  }

  /** PRD 13.5 dry run: the same checks as a create, nothing stored, always a result. */
  @Transactional(readOnly = true)
  public ValidationResult validate(AssignmentRequest request) {
    RosterPairing pairing = pairings.findForAssignment(request.pairingId());
    checkSlot(pairing, request.position(), request.slotNo());
    requireCrew(request.crewMemberId());
    List<Violation> found =
        rules.validate(
            pairing.getRosterPeriodId(),
            List.of(proposal(null, pairing.getId(), request)),
            List.of(),
            List.of(request.crewMemberId()));
    int errors = errorCount(found);
    return new ValidationResult(
        errors == 0, errors, found.size() - errors, violationViews.of(found));
  }

  /** PRD 13.5 steps 2 to 9, once per Idempotency-Key (PRD 15.3). */
  @Transactional
  public Outcome<AssignmentResponse> create(AssignmentRequest request, String idempotencyKey) {
    CurrentUser caller = CurrentUser.get();
    return idempotency.execute(
        caller.id(),
        idempotencyKey,
        "POST",
        PATH,
        request,
        HttpStatus.CREATED.value(),
        AssignmentResponse.class,
        () -> doCreate(request, caller));
  }

  private AssignmentResponse doCreate(AssignmentRequest request, CurrentUser caller) {
    RosterPairing pairing = pairings.findForAssignment(request.pairingId());
    RosterPeriod period = locks.lockPeriod(pairing.getRosterPeriodId());
    String reason = requireChangeAllowed(period, request.changeReason());
    checkSlot(pairing, request.position(), request.slotNo());
    requireCrew(request.crewMemberId());
    locks.lockCrew(List.of(request.crewMemberId()));
    requireFree(pairing, request.position(), request.slotNo(), request.crewMemberId());

    List<Violation> found =
        rules.validate(
            period.getId(),
            List.of(proposal(null, pairing.getId(), request)),
            List.of(),
            List.of(request.crewMemberId()));
    rejectOnErrors(found);

    Assignment assignment =
        new Assignment(
            pairing.getId(),
            request.crewMemberId(),
            request.position(),
            request.slotNo(),
            AssignmentSource.MANUAL,
            pairing.getSpanStart(),
            pairing.getSpanEnd(),
            caller.id());
    Assignment saved = save(assignment, pairing);
    metrics.assignmentsCreated(AssignmentSource.MANUAL.name(), 1);
    audit.record(
        AuditAction.ASSIGNMENT_CREATED,
        saved.getId(),
        period.getId(),
        null,
        AuditView.of(saved, reason));
    if (reason != null) {
      notifications.assignmentChanged(
          Change.ADDED,
          saved.getCrewMemberId(),
          pairing,
          saved.getPosition(),
          saved.getId(),
          reason);
    }
    return AssignmentResponse.of(saved, warnings(found));
  }

  /** Replaces the crew member on a slot; the same checks as a create (PRD 13.5). */
  @Transactional
  public AssignmentResponse update(UUID id, long expectedVersion, AssignmentUpdateRequest request) {
    Assignment assignment = find(id);
    RosterPairing pairing = pairings.findForAssignment(assignment.getPairingId());
    RosterPeriod period = locks.lockPeriod(pairing.getRosterPeriodId());
    String reason = requireChangeAllowed(period, request.changeReason());
    ETags.check(expectedVersion, assignment.getVersion());
    requireCrew(request.crewMemberId());
    locks.lockCrew(List.of(assignment.getCrewMemberId(), request.crewMemberId()));
    if (!request.crewMemberId().equals(assignment.getCrewMemberId())
        && assignments.existsByPairingIdAndCrewMemberId(pairing.getId(), request.crewMemberId())) {
      throw ApiException.duplicate();
    }

    List<Violation> found =
        rules.validate(
            period.getId(),
            List.of(
                new ProposedAssignment(
                    id,
                    pairing.getId(),
                    request.crewMemberId(),
                    assignment.getPosition(),
                    assignment.getSlotNo())),
            List.of(),
            List.of(request.crewMemberId()));
    rejectOnErrors(found);

    AuditView before = AuditView.of(assignment, null);
    UUID previousCrew = assignment.getCrewMemberId();
    assignment.changeCrew(request.crewMemberId());
    Assignment saved = save(assignment, pairing);
    audit.record(
        AuditAction.ASSIGNMENT_UPDATED, id, period.getId(), before, AuditView.of(saved, reason));
    if (reason != null && !previousCrew.equals(saved.getCrewMemberId())) {
      notifications.assignmentChanged(
          Change.REMOVED, previousCrew, pairing, saved.getPosition(), id, reason);
      notifications.assignmentChanged(
          Change.ADDED, saved.getCrewMemberId(), pairing, saved.getPosition(), id, reason);
    }
    return AssignmentResponse.of(saved, warnings(found));
  }

  @Transactional
  public void delete(UUID id, long expectedVersion, String changeReason) {
    Assignment assignment = find(id);
    RosterPairing pairing = pairings.findForAssignment(assignment.getPairingId());
    RosterPeriod period = locks.lockPeriod(pairing.getRosterPeriodId());
    if (changeReason != null
        && (changeReason.trim().length() < AssignmentDtos.REASON_MIN
            || changeReason.trim().length() > AssignmentDtos.REASON_MAX)) {
      throw ApiException.invalid("changeReason", "changeReasonRequired");
    }
    String reason = requireChangeAllowed(period, changeReason);
    ETags.check(expectedVersion, assignment.getVersion());
    locks.lockCrew(List.of(assignment.getCrewMemberId()));
    // An open swap request names this assignment: it is decided or cancelled first (ADR 0002).
    if (swaps.existsForAssignmentInStatus(
        id, List.of(SwapStatus.PENDING_PEER, SwapStatus.PENDING_SCHEDULER))) {
      throw ApiException.stateTransitionInvalid();
    }
    audit.record(
        AuditAction.ASSIGNMENT_DELETED,
        id,
        period.getId(),
        AuditView.of(assignment, null),
        reason == null ? null : Map.of("changeReason", reason));
    if (reason != null) {
      notifications.assignmentChanged(
          Change.REMOVED,
          assignment.getCrewMemberId(),
          pairing,
          assignment.getPosition(),
          id,
          reason);
    }
    assignments.delete(assignment);
    assignments.flush();
  }

  /**
   * PRD 13.5 step 2 and PRD 12: DRAFT accepts any change; PUBLISHED without a reason is
   * PERIOD_NOT_EDITABLE and with a reason shorter than 5 characters (after trimming) is
   * VALIDATION_FAILED; ARCHIVED accepts none. Returns the reason to record, null on a DRAFT period.
   */
  private static String requireChangeAllowed(RosterPeriod period, String changeReason) {
    if (period.getStatus() == PeriodStatus.ARCHIVED) {
      throw ApiException.periodNotEditable();
    }
    if (period.getStatus() == PeriodStatus.DRAFT) {
      return null;
    }
    String reason = changeReason == null ? "" : changeReason.trim();
    if (reason.isEmpty()) {
      throw ApiException.periodNotEditable();
    }
    if (reason.length() < AssignmentDtos.REASON_MIN) {
      throw ApiException.invalid("changeReason", "changeReasonRequired");
    }
    return reason;
  }

  /** PRD 13.5 step 3: the position is in the complement and the slot within its count. */
  private void checkSlot(RosterPairing pairing, Position position, int slotNo) {
    if (pairing.getStatus() != PairingStatus.ACTIVE) {
      throw ApiException.invalid("pairingId", "pairingCancelled");
    }
    int required =
        aircraftTypes
            .findById(pairing.getAircraftTypeId())
            .orElseThrow()
            .complementByPosition()
            .getOrDefault(position, 0);
    if (required == 0) {
      throw ApiException.invalid("position", "positionNotInComplement");
    }
    if (slotNo > required) {
      throw ApiException.invalid("slotNo", "slotOutOfRange");
    }
  }

  /**
   * The checks of {@code uq_assignment_slot} and {@code uq_assignment_crew_pairing}, made before
   * the rule engine so a duplicate is 409 DUPLICATE_RESOURCE (PRD 13.5 step 7) rather than an
   * overlap of the pairing with itself. The constraints still decide races.
   */
  private void requireFree(RosterPairing pairing, Position position, int slotNo, UUID crewId) {
    if (assignments.existsByPairingIdAndPositionAndSlotNo(pairing.getId(), position, (short) slotNo)
        || assignments.existsByPairingIdAndCrewMemberId(pairing.getId(), crewId)) {
      throw ApiException.duplicate();
    }
  }

  /** PRD 12 example: an unknown crew member is VALIDATION_FAILED on crewMemberId. */
  private void requireCrew(UUID crewMemberId) {
    if (!crewMembers.existsById(crewMemberId)) {
      throw ApiException.invalid("crewMemberId", "crewMemberNotFound");
    }
  }

  /** PRD 13.5 step 7: database fences become API errors, never a 500. */
  private Assignment save(Assignment assignment, RosterPairing pairing) {
    try {
      return assignments.saveAndFlush(assignment);
    } catch (DataIntegrityViolationException e) {
      if (Constraints.violated(e, OverlapExplainer.CONSTRAINT)) {
        throw ApiException.withViolations(
            ErrorCode.ASSIGNMENT_REJECTED,
            List.of(
                overlaps.explain(
                    assignment.getCrewMemberId(),
                    pairing.getId(),
                    pairing.getSpanStart(),
                    pairing.getSpanEnd())));
      }
      if (Constraints.violated(e, SLOT_CONSTRAINT)
          || Constraints.violated(e, CREW_PAIRING_CONSTRAINT)) {
        throw ApiException.duplicate();
      }
      throw e;
    }
  }

  private static ProposedAssignment proposal(
      UUID assignmentId, UUID pairingId, AssignmentRequest request) {
    return new ProposedAssignment(
        assignmentId, pairingId, request.crewMemberId(), request.position(), request.slotNo());
  }

  private static void rejectOnErrors(List<Violation> found) {
    if (errorCount(found) > 0) {
      throw ApiException.withViolations(ErrorCode.ASSIGNMENT_REJECTED, found);
    }
  }

  private static int errorCount(List<Violation> found) {
    return (int) found.stream().filter(v -> v.severity() == Severity.ERROR).count();
  }

  private List<ViolationResponse> warnings(List<Violation> found) {
    return violationViews.of(found.stream().filter(v -> v.severity() == Severity.WARNING).toList());
  }

  private Assignment find(UUID id) {
    return assignments.findById(id).orElseThrow(ApiException::notFound);
  }
}
