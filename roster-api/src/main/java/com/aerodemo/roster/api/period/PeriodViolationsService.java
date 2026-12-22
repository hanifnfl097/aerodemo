package com.aerodemo.roster.api.period;

import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ViolationViews;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodViolationsResponse;
import com.aerodemo.roster.api.validation.RuleValidationPort;
import com.aerodemo.roster.persistence.roster.RosterPairingRepository;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Validation of a whole period (PRD 9 "Validasi satu periode", 13.3). The snapshot reaches back to
 * the start of the year for the cumulative limits, so violations that belong to an earlier period
 * are dropped: one is kept when it names a pairing of this period, or, naming none, when its window
 * overlaps the period's dates (ADR 0002).
 */
@Service
public class PeriodViolationsService {

  private final RosterPeriodRepository periods;
  private final RosterPairingRepository pairings;
  private final RuleValidationPort rules;
  private final RuleSettings settings;
  private final ViolationViews views;

  PeriodViolationsService(
      RosterPeriodRepository periods,
      RosterPairingRepository pairings,
      RuleValidationPort rules,
      RuleSettings settings,
      ViolationViews views) {
    this.periods = periods;
    this.pairings = pairings;
    this.rules = rules;
    this.settings = settings;
    this.views = views;
  }

  /** Filters are optional and combine with AND; the counts describe the filtered list. */
  @Transactional(readOnly = true)
  public PeriodViolationsResponse violations(
      UUID periodId, Severity severity, UUID crewMemberId, String code) {
    RosterPeriod period = periods.findById(periodId).orElseThrow(ApiException::notFound);
    List<Violation> found =
        inPeriod(period).stream()
            .filter(v -> severity == null || v.severity() == severity)
            .filter(v -> crewMemberId == null || crewMemberId.equals(v.crewId()))
            .filter(v -> code == null || code.equals(v.code()))
            .toList();
    int errors = (int) found.stream().filter(v -> v.severity() == Severity.ERROR).count();
    return new PeriodViolationsResponse(errors, found.size() - errors, views.of(found));
  }

  /** Every violation of the whole-period validation that belongs to the period. */
  @Transactional(readOnly = true)
  public List<Violation> inPeriod(RosterPeriod period) {
    Set<UUID> ofPeriod = Set.copyOf(pairings.findIdsByRosterPeriodId(period.getId()));
    Instant from = period.getStartDate().atStartOfDay(settings.zone()).toInstant();
    Instant to = period.getEndDate().plusDays(1).atStartOfDay(settings.zone()).toInstant();
    return rules.validatePeriod(period.getId()).stream()
        .filter(v -> belongsToPeriod(v, ofPeriod, from, to))
        .toList();
  }

  static boolean belongsToPeriod(Violation v, Set<UUID> ofPeriod, Instant from, Instant to) {
    if (!v.pairingIds().isEmpty()) {
      return v.pairingIds().stream().anyMatch(ofPeriod::contains);
    }
    if (v.windowStart() == null || v.windowEnd() == null) {
      return true;
    }
    return v.windowStart().isBefore(to) && v.windowEnd().isAfter(from);
  }
}
