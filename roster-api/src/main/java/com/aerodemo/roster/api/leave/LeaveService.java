package com.aerodemo.roster.api.leave;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.leave.LeaveConflicts.Result;
import com.aerodemo.roster.api.leave.LeaveDtos.ApproveRequest;
import com.aerodemo.roster.api.leave.LeaveDtos.LeaveCreateRequest;
import com.aerodemo.roster.api.leave.LeaveDtos.LeaveResponse;
import com.aerodemo.roster.api.leave.LeaveDtos.RejectRequest;
import com.aerodemo.roster.api.notification.NotificationService;
import com.aerodemo.roster.api.period.RosterLocks;
import com.aerodemo.roster.persistence.crew.CrewAbsence;
import com.aerodemo.roster.persistence.crew.CrewAbsenceRepository;
import com.aerodemo.roster.persistence.request.LeaveRequest;
import com.aerodemo.roster.persistence.request.LeaveRequestRepository;
import com.aerodemo.roster.persistence.request.LeaveStatus;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.AbsenceType;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Leave requests of PRD 13.8: a crew member asks, a scheduler decides. Approval turns the request
 * into a crew absence, refused while the crew member still has assignments on those dates.
 */
@Service
public class LeaveService {

  static final Map<String, String> SORTS =
      Map.of("startDate", "startDate", "createdAt", "createdAt", "status", "status");

  private final LeaveRequestRepository leaves;
  private final CrewAbsenceRepository absences;
  private final LeaveConflicts conflicts;
  private final RosterLocks locks;
  private final AuditService audit;
  private final NotificationService notifications;
  private final RuleSettings settings;
  private final Clock clock;

  public LeaveService(
      LeaveRequestRepository leaves,
      CrewAbsenceRepository absences,
      LeaveConflicts conflicts,
      RosterLocks locks,
      AuditService audit,
      NotificationService notifications,
      RuleSettings settings,
      Clock clock) {
    this.leaves = leaves;
    this.absences = absences;
    this.conflicts = conflicts;
    this.locks = locks;
    this.audit = audit;
    this.notifications = notifications;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * PRD 13.8 create. Besides the PRD checks (past dates, overlap with an absence) a request may not
   * overlap the crew member's own PENDING request (ADR 0002), so two approvals cannot collide.
   */
  @Transactional
  public LeaveResponse create(LeaveCreateRequest request) {
    CurrentUser caller = CurrentUser.get();
    UUID crewId = caller.crewMemberId();
    if (request.type() == AbsenceType.SICK) {
      throw ApiException.invalid("type", "sickNotRequestable");
    }
    if (request.endDate().isBefore(request.startDate())) {
      throw ApiException.invalid("endDate", "endDateBeforeStartDate");
    }
    if (request.startDate().isBefore(LocalDate.ofInstant(clock.instant(), settings.zone()))) {
      throw ApiException.invalid("startDate", "dateInPast");
    }
    // Serialises two requests of the same crew member, so the overlap checks hold.
    locks.lockCrew(List.of(crewId));
    requireNoAbsenceOverlap(crewId, request.startDate(), request.endDate());
    if (leaves.existsOverlapping(
        crewId, LeaveStatus.PENDING, request.startDate(), request.endDate())) {
      throw ApiException.invalid("startDate", "leaveOverlap");
    }
    LeaveRequest saved =
        leaves.saveAndFlush(
            new LeaveRequest(
                crewId,
                request.type(),
                request.startDate(),
                request.endDate(),
                blankToNull(request.reason())));
    Result found =
        conflicts.check(crewId, saved.getType(), saved.getStartDate(), saved.getEndDate());
    LeaveResponse response = LeaveResponse.of(saved, found.conflicts());
    audit.record(AuditAction.LEAVE_REQUESTED, saved.getId(), null, null, auditView(saved));
    return response;
  }

  /** Crew members see only their own requests; {@code crewMemberId} is a scheduler filter. */
  @Transactional(readOnly = true)
  public PageResponse<LeaveResponse> list(
      LeaveStatus status, UUID crewMemberId, LocalDate from, LocalDate to, PageQuery page) {
    CurrentUser caller = CurrentUser.get();
    if (from != null && to != null && to.isBefore(from)) {
      throw ApiException.invalid("to", "toBeforeFrom");
    }
    UUID crewFilter = crewMemberId;
    if (caller.isCrew()) {
      if (crewMemberId != null && !crewMemberId.equals(caller.crewMemberId())) {
        throw ApiException.invalid("crewMemberId", "crewMemberFilterNotAllowed");
      }
      crewFilter = caller.crewMemberId();
    }
    Specification<LeaveRequest> spec = Specification.unrestricted();
    if (crewFilter != null) {
      UUID id = crewFilter;
      spec = spec.and((root, q, cb) -> cb.equal(root.get("crewMemberId"), id));
    }
    if (status != null) {
      spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
    }
    if (from != null) {
      spec = spec.and((root, q, cb) -> cb.greaterThanOrEqualTo(root.get("endDate"), from));
    }
    if (to != null) {
      spec = spec.and((root, q, cb) -> cb.lessThanOrEqualTo(root.get("startDate"), to));
    }
    return PageResponse.of(
        leaves.findAll(spec, page.toPageable(SORTS, Sort.by(Sort.Direction.DESC, "createdAt"))),
        l -> LeaveResponse.of(l, List.of()));
  }

  @Transactional(readOnly = true)
  public LeaveResponse get(UUID id) {
    LeaveRequest leave = findVisible(id, CurrentUser.get());
    return LeaveResponse.of(leave, currentConflicts(leave).conflicts());
  }

  /** PRD 13.8 approve: re-checks conflicts on current data under the crew lock. */
  @Transactional
  public LeaveResponse approve(UUID id, long expectedVersion, ApproveRequest request) {
    LeaveRequest leave = leaves.findById(id).orElseThrow(ApiException::notFound);
    ETags.check(expectedVersion, leave.getVersion());
    requirePending(leave);
    locks.lockCrew(List.of(leave.getCrewMemberId()));
    Result found = currentConflicts(leave);
    if (!found.isEmpty()) {
      throw ApiException.withViolations(
          ErrorCode.LEAVE_CONFLICTS_WITH_ASSIGNMENTS, found.violations());
    }
    requireNoAbsenceOverlap(leave.getCrewMemberId(), leave.getStartDate(), leave.getEndDate());
    Map<String, Object> before = auditView(leave);
    leave.decide(
        LeaveStatus.APPROVED,
        CurrentUser.get().id(),
        clock.instant(),
        request == null ? null : blankToNull(request.note()));
    LeaveRequest saved = leaves.saveAndFlush(leave);
    CrewAbsence absence =
        absences.saveAndFlush(
            new CrewAbsence(
                saved.getCrewMemberId(),
                saved.getType(),
                saved.getStartDate(),
                saved.getEndDate(),
                saved.getId(),
                saved.getReason()));
    Map<String, Object> after = auditView(saved);
    after.put("absenceId", absence.getId());
    audit.record(AuditAction.LEAVE_APPROVED, saved.getId(), null, before, after);
    notifications.leaveDecided(saved);
    return LeaveResponse.of(saved, List.of());
  }

  @Transactional
  public LeaveResponse reject(UUID id, long expectedVersion, RejectRequest request) {
    LeaveRequest leave = leaves.findById(id).orElseThrow(ApiException::notFound);
    ETags.check(expectedVersion, leave.getVersion());
    requirePending(leave);
    Map<String, Object> before = auditView(leave);
    leave.decide(
        LeaveStatus.REJECTED, CurrentUser.get().id(), clock.instant(), request.note().trim());
    LeaveRequest saved = leaves.saveAndFlush(leave);
    audit.record(AuditAction.LEAVE_REJECTED, saved.getId(), null, before, auditView(saved));
    notifications.leaveDecided(saved);
    return LeaveResponse.of(saved, List.of());
  }

  /** PRD 13.8 cancel: the requesting crew member, only while PENDING. */
  @Transactional
  public LeaveResponse cancel(UUID id) {
    CurrentUser caller = CurrentUser.get();
    LeaveRequest leave = findVisible(id, caller);
    requirePending(leave);
    Map<String, Object> before = auditView(leave);
    leave.cancel();
    LeaveRequest saved = leaves.saveAndFlush(leave);
    audit.record(AuditAction.LEAVE_CANCELLED, saved.getId(), null, before, auditView(saved));
    return LeaveResponse.of(saved, List.of());
  }

  private Result currentConflicts(LeaveRequest leave) {
    if (leave.getStatus() != LeaveStatus.PENDING) {
      return new Result(List.of(), List.of());
    }
    return conflicts.check(
        leave.getCrewMemberId(), leave.getType(), leave.getStartDate(), leave.getEndDate());
  }

  private void requireNoAbsenceOverlap(UUID crewId, LocalDate start, LocalDate end) {
    if (!absences.findOverlapping(crewId, start, end).isEmpty()) {
      throw ApiException.invalid("startDate", "absenceOverlap");
    }
  }

  private static void requirePending(LeaveRequest leave) {
    if (leave.getStatus() != LeaveStatus.PENDING) {
      throw ApiException.stateTransitionInvalid();
    }
  }

  /** Someone else's request is NOT_FOUND for a crew member (PRD 14), never FORBIDDEN. */
  private LeaveRequest findVisible(UUID id, CurrentUser caller) {
    LeaveRequest leave = leaves.findById(id).orElseThrow(ApiException::notFound);
    if (!caller.canSeeCrew(leave.getCrewMemberId())) {
      throw ApiException.notFound();
    }
    return leave;
  }

  private static Map<String, Object> auditView(LeaveRequest leave) {
    Map<String, Object> view = new LinkedHashMap<>();
    view.put("crewMemberId", leave.getCrewMemberId());
    view.put("type", leave.getType().name());
    view.put("startDate", leave.getStartDate().toString());
    view.put("endDate", leave.getEndDate().toString());
    view.put("status", leave.getStatus().name());
    if (leave.getDecisionNote() != null) {
      view.put("decisionNote", leave.getDecisionNote());
    }
    return view;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
