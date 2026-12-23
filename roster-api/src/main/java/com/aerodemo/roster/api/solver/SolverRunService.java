package com.aerodemo.roster.api.solver;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.error.ViolationViews;
import com.aerodemo.roster.api.common.metrics.RosterMetrics;
import com.aerodemo.roster.api.idempotency.IdempotencyService;
import com.aerodemo.roster.api.idempotency.IdempotencyService.Outcome;
import com.aerodemo.roster.api.period.RosterLocks;
import com.aerodemo.roster.api.solver.SolverDtos.AcceptMode;
import com.aerodemo.roster.api.solver.SolverDtos.AcceptRequest;
import com.aerodemo.roster.api.solver.SolverDtos.AcceptResponse;
import com.aerodemo.roster.api.solver.SolverDtos.CreatedResponse;
import com.aerodemo.roster.api.solver.SolverDtos.ParamsResponse;
import com.aerodemo.roster.api.solver.SolverDtos.RejectedResponse;
import com.aerodemo.roster.api.solver.SolverDtos.RejectionCode;
import com.aerodemo.roster.api.solver.SolverDtos.SolverRunRequest;
import com.aerodemo.roster.api.solver.SolverDtos.SolverRunResponse;
import com.aerodemo.roster.api.solver.SolverDtos.StatsResponse;
import com.aerodemo.roster.api.solver.SolverDtos.SuggestionResponse;
import com.aerodemo.roster.api.solver.SolverDtos.SuggestionsResponse;
import com.aerodemo.roster.api.solver.SolverDtos.WeightsResponse;
import com.aerodemo.roster.api.validation.RuleValidationPort;
import com.aerodemo.roster.api.validation.RuleValidationPort.ProposedAssignment;
import com.aerodemo.roster.persistence.assignment.Assignment;
import com.aerodemo.roster.persistence.assignment.AssignmentRepository;
import com.aerodemo.roster.persistence.assignment.AssignmentSource;
import com.aerodemo.roster.persistence.roster.PairingStatus;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.roster.RosterPairing;
import com.aerodemo.roster.persistence.roster.RosterPairingRepository;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import com.aerodemo.roster.persistence.solver.SolverRunParams;
import com.aerodemo.roster.persistence.solver.SolverRunStatus;
import com.aerodemo.roster.persistence.solver.SolverRunStore;
import com.aerodemo.roster.persistence.solver.SolverRunStore.Run;
import com.aerodemo.roster.persistence.solver.SolverRunStore.Suggestion;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Solver runs of PRD 13.10. The API only queues, reads, cancels and accepts; the worker (module
 * roster-solver) solves. Runs are plain JDBC rows (ADR 0002) so a cancel here and a finish in the
 * worker are each one conditional update and never overwrite each other.
 */
@Service
public class SolverRunService {

  static final String PERIOD_PATH = "/api/v1/roster-periods/%s/solver-runs";

  private final SolverRunStore runs;
  private final RosterPeriodRepository periods;
  private final RosterPairingRepository pairings;
  private final AssignmentRepository assignments;
  private final RosterLocks locks;
  private final RuleValidationPort rules;
  private final ViolationViews violationViews;
  private final IdempotencyService idempotency;
  private final AuditService audit;
  private final JsonMapper json;
  private final Clock clock;
  private final RosterMetrics metrics;

  public SolverRunService(
      SolverRunStore runs,
      RosterPeriodRepository periods,
      RosterPairingRepository pairings,
      AssignmentRepository assignments,
      RosterLocks locks,
      RuleValidationPort rules,
      ViolationViews violationViews,
      IdempotencyService idempotency,
      AuditService audit,
      JsonMapper json,
      Clock clock,
      RosterMetrics metrics) {
    this.runs = runs;
    this.periods = periods;
    this.pairings = pairings;
    this.assignments = assignments;
    this.locks = locks;
    this.rules = rules;
    this.violationViews = violationViews;
    this.idempotency = idempotency;
    this.audit = audit;
    this.json = json;
    this.clock = clock;
    this.metrics = metrics;
  }

  /** Queues a run, once per Idempotency-Key (PRD 15.3). */
  @Transactional
  public Outcome<SolverRunResponse> request(
      UUID periodId, SolverRunRequest request, String idempotencyKey) {
    CurrentUser caller = CurrentUser.get();
    SolverRunRequest body = request == null ? new SolverRunRequest(null, null, null) : request;
    return idempotency.execute(
        caller.id(),
        idempotencyKey,
        "POST",
        PERIOD_PATH.formatted(periodId),
        body,
        HttpStatus.ACCEPTED.value(),
        SolverRunResponse.class,
        () -> doRequest(periodId, body, caller));
  }

  private SolverRunResponse doRequest(UUID periodId, SolverRunRequest request, CurrentUser caller) {
    RosterPeriod period = locks.lockPeriod(periodId);
    RosterLocks.requireDraft(period);
    if (runs.hasActiveRun(periodId)) {
      throw ApiException.of(ErrorCode.SOLVER_RUN_ACTIVE);
    }
    SolverRunParams params = withDefaults(request);
    UUID id;
    try {
      id = runs.insert(periodId, caller.id(), json.writeValueAsString(params));
    } catch (DuplicateKeyException raced) {
      // ux_solver_runs_active_period (V11): another request queued a run in the meantime.
      throw ApiException.of(ErrorCode.SOLVER_RUN_ACTIVE);
    }
    SolverRunResponse response = view(runs.find(id).orElseThrow());
    audit.record(AuditAction.SOLVER_RUN_REQUESTED, id, periodId, null, params);
    return response;
  }

  @Transactional(readOnly = true)
  public List<SolverRunResponse> history(UUID periodId) {
    if (!periods.existsById(periodId)) {
      throw ApiException.notFound();
    }
    return runs.forPeriod(periodId).stream().map(this::view).toList();
  }

  @Transactional(readOnly = true)
  public SolverRunResponse get(UUID id) {
    return view(find(id));
  }

  /**
   * Suggestions plus the violations of the current roster with all of them added (PRD 13.10). A run
   * without {@code lockExisting} also takes the period's older SOLVER assignments away, as
   * accepting it would.
   */
  @Transactional(readOnly = true)
  public SuggestionsResponse suggestions(UUID id) {
    Run run = find(id);
    List<Suggestion> suggestions = runs.suggestions(id);
    List<SuggestionResponse> views =
        suggestions.stream()
            .map(
                s ->
                    new SuggestionResponse(
                        s.id(),
                        s.pairingId(),
                        s.pairingCode(),
                        s.crewMemberId(),
                        s.position(),
                        s.slotNo()))
            .toList();
    if (suggestions.isEmpty()) {
      return new SuggestionsResponse(views, List.of());
    }
    List<ProposedAssignment> proposed =
        suggestions.stream()
            .map(
                s ->
                    new ProposedAssignment(
                        s.id(), s.pairingId(), s.crewMemberId(), s.position(), s.slotNo()))
            .toList();
    List<Assignment> released = released(run);
    Set<UUID> scope = new HashSet<>();
    suggestions.forEach(s -> scope.add(s.crewMemberId()));
    released.forEach(a -> scope.add(a.getCrewMemberId()));
    List<Violation> found =
        rules.validate(
            run.rosterPeriodId(),
            proposed,
            released.stream().map(Assignment::getId).toList(),
            scope);
    return new SuggestionsResponse(views, violationViews.of(found));
  }

  /**
   * PRD 13.10 accept: each suggestion is checked again on the roster as it is now, including the
   * ones this request already stored; the rest are reported, never an error for the whole request.
   * One audit entry covers the whole acceptance (ADR 0002).
   */
  @Transactional
  public AcceptResponse accept(UUID id, AcceptRequest request) {
    Run run = find(id);
    List<UUID> selected = request.suggestionIds() == null ? List.of() : request.suggestionIds();
    if (request.mode() == AcceptMode.SELECTED && selected.isEmpty()) {
      throw ApiException.invalid("suggestionIds", "suggestionIdsRequired");
    }
    if (request.mode() == AcceptMode.ALL && !selected.isEmpty()) {
      throw ApiException.invalid("suggestionIds", "suggestionIdsForbidden");
    }
    RosterPeriod period = locks.lockPeriod(run.rosterPeriodId());
    if (period.getStatus() != PeriodStatus.DRAFT) {
      throw ApiException.periodNotEditable();
    }
    if (run.status() != SolverRunStatus.SUCCEEDED) {
      throw ApiException.stateTransitionInvalid();
    }
    List<Suggestion> chosen =
        request.mode() == AcceptMode.ALL
            ? runs.suggestions(id)
            : runs.suggestions(id, Set.copyOf(selected));
    if (request.mode() == AcceptMode.SELECTED && chosen.size() != Set.copyOf(selected).size()) {
      throw ApiException.invalid("suggestionIds", "suggestionNotInRun");
    }

    List<Assignment> released = released(run);
    Set<UUID> crew = new HashSet<>();
    chosen.forEach(s -> crew.add(s.crewMemberId()));
    released.forEach(a -> crew.add(a.getCrewMemberId()));
    locks.lockCrew(crew);
    List<UUID> removedIds = released.stream().map(Assignment::getId).toList();
    if (!released.isEmpty()) {
      assignments.deleteAll(released);
      assignments.flush();
    }

    UUID caller = CurrentUser.get().id();
    List<CreatedResponse> created = new ArrayList<>();
    List<RejectedResponse> rejected = new ArrayList<>();
    for (Suggestion suggestion : chosen) {
      RosterPairing pairing = pairings.findById(suggestion.pairingId()).orElseThrow();
      RejectionCode code = precheck(suggestion, pairing);
      if (code != null) {
        rejected.add(new RejectedResponse(suggestion.id(), code, List.of()));
        continue;
      }
      List<Violation> errors =
          rules
              .validate(
                  period.getId(),
                  List.of(
                      new ProposedAssignment(
                          null,
                          suggestion.pairingId(),
                          suggestion.crewMemberId(),
                          suggestion.position(),
                          suggestion.slotNo())),
                  List.of(),
                  List.of(suggestion.crewMemberId()))
              .stream()
              .filter(v -> v.severity() == Severity.ERROR)
              .toList();
      if (!errors.isEmpty()) {
        rejected.add(
            new RejectedResponse(
                suggestion.id(), RejectionCode.RULE_ERROR, violationViews.of(errors)));
        continue;
      }
      Assignment assignment =
          new Assignment(
              pairing.getId(),
              suggestion.crewMemberId(),
              suggestion.position(),
              suggestion.slotNo(),
              AssignmentSource.SOLVER,
              pairing.getSpanStart(),
              pairing.getSpanEnd(),
              caller);
      assignment.markFromSolver(id);
      Assignment saved = assignments.saveAndFlush(assignment);
      created.add(new CreatedResponse(suggestion.id(), saved.getId()));
    }

    Map<String, Object> after = new LinkedHashMap<>();
    after.put("mode", request.mode().name());
    after.put("createdAssignmentIds", created.stream().map(CreatedResponse::assignmentId).toList());
    after.put("removedAssignmentIds", removedIds);
    after.put(
        "rejected",
        rejected.stream()
            .map(r -> Map.of("suggestionId", r.suggestionId(), "code", r.code().name()))
            .toList());
    audit.record(AuditAction.SOLVER_RUN_ACCEPTED, id, period.getId(), null, after);
    metrics.assignmentsCreated(AssignmentSource.SOLVER.name(), created.size());
    return new AcceptResponse(created, rejected, removedIds);
  }

  /** QUEUED or RUNNING to CANCELLED (PRD 13.10); the worker notices at its next heartbeat. */
  @Transactional
  public SolverRunResponse cancel(UUID id) {
    Run run = find(id);
    if (!runs.cancel(id, clock.instant())) {
      throw ApiException.stateTransitionInvalid();
    }
    audit.record(
        AuditAction.SOLVER_RUN_CANCELLED,
        id,
        run.rosterPeriodId(),
        Map.of("status", run.status().name()),
        Map.of("status", SolverRunStatus.CANCELLED.name()));
    return view(runs.find(id).orElseThrow());
  }

  /** The checks a database fence would make, so they become a rejection rather than an error. */
  private RejectionCode precheck(Suggestion suggestion, RosterPairing pairing) {
    if (pairing.getStatus() != PairingStatus.ACTIVE) {
      return RejectionCode.PAIRING_CANCELLED;
    }
    if (assignments.existsByPairingIdAndPositionAndSlotNo(
        suggestion.pairingId(), suggestion.position(), (short) suggestion.slotNo())) {
      return RejectionCode.SLOT_TAKEN;
    }
    if (assignments.existsByPairingIdAndCrewMemberId(
        suggestion.pairingId(), suggestion.crewMemberId())) {
      return RejectionCode.CREW_TAKEN;
    }
    return null;
  }

  /**
   * Older SOLVER assignments a run without {@code lockExisting} replaces (PRD 17.2); assignments
   * this run already created stay, so a second accept cannot undo the first.
   */
  private List<Assignment> released(Run run) {
    if (params(run).lockExisting()) {
      return List.of();
    }
    return assignments.findSolverAssignmentsOfPeriod(run.rosterPeriodId()).stream()
        .filter(a -> !run.id().equals(a.getSolverRunId()))
        .toList();
  }

  private Run find(UUID id) {
    return runs.find(id).orElseThrow(ApiException::notFound);
  }

  private SolverRunParams params(Run run) {
    return json.readValue(run.params(), SolverRunParams.class);
  }

  private SolverRunResponse view(Run run) {
    SolverRunParams params = params(run);
    return new SolverRunResponse(
        run.id(),
        run.rosterPeriodId(),
        run.status(),
        new ParamsResponse(
            params.timeLimitSeconds(),
            params.lockExisting(),
            new WeightsResponse(params.weights().fairness())),
        run.requestedBy(),
        run.createdAt(),
        run.startedAt(),
        run.finishedAt(),
        run.stats() == null ? null : json.readValue(run.stats(), StatsResponse.class),
        runs.suggestionCount(run.id()),
        run.errorMessage(),
        run.version());
  }

  private static SolverRunParams withDefaults(SolverRunRequest request) {
    int timeLimit =
        request.timeLimitSeconds() == null
            ? SolverDtos.DEFAULT_TIME_LIMIT
            : request.timeLimitSeconds();
    boolean lockExisting =
        request.lockExisting() == null ? SolverDtos.DEFAULT_LOCK_EXISTING : request.lockExisting();
    int fairness =
        request.weights() == null || request.weights().fairness() == null
            ? SolverDtos.DEFAULT_FAIRNESS
            : request.weights().fairness();
    return new SolverRunParams(timeLimit, lockExisting, new SolverRunParams.Weights(fairness));
  }
}
