package com.aerodemo.roster.api.period;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.idempotency.IdempotencyService;
import com.aerodemo.roster.api.idempotency.IdempotencyService.Outcome;
import com.aerodemo.roster.api.notification.NotificationService;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodResponse;
import com.aerodemo.roster.api.period.PeriodDtos.ReopenAudit;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.roster.PeriodSummaryQueries;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Status changes of a roster period (PRD 13.4, 16): DRAFT to PUBLISHED, PUBLISHED back to DRAFT,
 * PUBLISHED to ARCHIVED. Each takes the period's exclusive lock, so it waits for running roster
 * writes (which hold the shared lock) and those that follow see the new status (PRD 15.1).
 */
@Service
public class PeriodLifecycleService {

  static final String COMPLEMENT_INCOMPLETE = "COMPLEMENT_INCOMPLETE";

  private final RosterPeriodRepository periods;
  private final PeriodViolationsService violations;
  private final PeriodSummaryQueries queries;
  private final RuleSettings settings;
  private final NotificationService notifications;
  private final IdempotencyService idempotency;
  private final AuditService audit;
  private final Clock clock;

  PeriodLifecycleService(
      RosterPeriodRepository periods,
      PeriodViolationsService violations,
      PeriodSummaryQueries queries,
      RuleSettings settings,
      NotificationService notifications,
      IdempotencyService idempotency,
      AuditService audit,
      Clock clock) {
    this.periods = periods;
    this.violations = violations;
    this.queries = queries;
    this.settings = settings;
    this.notifications = notifications;
    this.idempotency = idempotency;
    this.audit = audit;
    this.clock = clock;
  }

  /**
   * Publishes when the period has no ERROR and, with {@code publish.require-full-complement}, no
   * unfilled seat (PRD 10). Once per Idempotency-Key (PRD 15.3).
   */
  @Transactional
  public Outcome<PeriodResponse> publish(UUID id, long expectedVersion, String idempotencyKey) {
    CurrentUser caller = CurrentUser.get();
    return idempotency.execute(
        caller.id(),
        idempotencyKey,
        "POST",
        "/api/v1/roster-periods/" + id + "/publish",
        Map.of("version", expectedVersion),
        HttpStatus.OK.value(),
        PeriodResponse.class,
        () -> doPublish(id, expectedVersion, caller));
  }

  private PeriodResponse doPublish(UUID id, long expectedVersion, CurrentUser caller) {
    RosterPeriod period = lockForChange(id, expectedVersion, PeriodStatus.PUBLISHED);
    List<Violation> blocking = blocking(violations.inPeriod(period));
    if (!blocking.isEmpty()) {
      throw ApiException.withViolations(ErrorCode.PERIOD_HAS_ERRORS, blocking);
    }
    PeriodResponse before = PeriodResponse.of(period);
    // timestamptz keeps microseconds; truncating keeps the response equal to a later read.
    period.publish(caller.id(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
    RosterPeriod saved = periods.saveAndFlush(period);
    PeriodResponse after = PeriodResponse.of(saved);
    audit.record(AuditAction.PERIOD_PUBLISHED, saved.getId(), saved.getId(), before, after);
    notifications.rosterPublished(saved, queries.assignedCrew(saved.getId()));
    return after;
  }

  /** PUBLISHED back to DRAFT with a mandatory reason, recorded in the audit (ADMIN only). */
  @Transactional
  public PeriodResponse reopen(UUID id, long expectedVersion, String reason) {
    RosterPeriod period = lockForChange(id, expectedVersion, PeriodStatus.DRAFT);
    PeriodResponse before = PeriodResponse.of(period);
    period.reopen();
    RosterPeriod saved = periods.saveAndFlush(period);
    PeriodResponse after = PeriodResponse.of(saved);
    audit.record(
        AuditAction.PERIOD_REOPENED,
        saved.getId(),
        saved.getId(),
        before,
        new ReopenAudit(after, reason.trim()));
    return after;
  }

  /** PUBLISHED to ARCHIVED; the period is read-only from then on. */
  @Transactional
  public PeriodResponse archive(UUID id, long expectedVersion) {
    RosterPeriod period = lockForChange(id, expectedVersion, PeriodStatus.ARCHIVED);
    PeriodResponse before = PeriodResponse.of(period);
    period.archive();
    RosterPeriod saved = periods.saveAndFlush(period);
    PeriodResponse after = PeriodResponse.of(saved);
    audit.record(AuditAction.PERIOD_ARCHIVED, saved.getId(), saved.getId(), before, after);
    return after;
  }

  /** ERROR violations, plus unfilled seats when a full complement is required (PRD 10). */
  List<Violation> blocking(List<Violation> found) {
    boolean fullComplement = settings.config().requireFullComplement();
    return found.stream()
        .filter(
            v ->
                v.severity() == Severity.ERROR
                    || (fullComplement && COMPLEMENT_INCOMPLETE.equals(v.code())))
        .toList();
  }

  private RosterPeriod lockForChange(UUID id, long expectedVersion, PeriodStatus target) {
    RosterPeriod period = periods.findForStatusChange(id).orElseThrow(ApiException::notFound);
    ETags.check(expectedVersion, period.getVersion());
    if (!period.getStatus().canMoveTo(target)) {
      throw ApiException.stateTransitionInvalid();
    }
    return period;
  }
}
