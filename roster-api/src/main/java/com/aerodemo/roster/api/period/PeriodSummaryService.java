package com.aerodemo.roster.api.period;

import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.period.PeriodDtos.CrewHours;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodSummaryResponse;
import com.aerodemo.roster.api.period.PeriodDtos.SlotCounts;
import com.aerodemo.roster.persistence.roster.PeriodSummaryQueries;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Summary of a period (PRD 13.4): pairings, seats, violation counts and the flight time of each
 * assigned crew member over the legs departing inside the period's dates (calendar zone).
 */
@Service
public class PeriodSummaryService {

  private final RosterPeriodRepository periods;
  private final PeriodSummaryQueries queries;
  private final PeriodViolationsService violations;
  private final RuleSettings settings;

  PeriodSummaryService(
      RosterPeriodRepository periods,
      PeriodSummaryQueries queries,
      PeriodViolationsService violations,
      RuleSettings settings) {
    this.periods = periods;
    this.queries = queries;
    this.violations = violations;
    this.settings = settings;
  }

  @Transactional(readOnly = true)
  public PeriodSummaryResponse summary(UUID periodId) {
    RosterPeriod period = periods.findById(periodId).orElseThrow(ApiException::notFound);
    PeriodSummaryQueries.Slots slots = queries.slots(periodId);
    List<Violation> found = violations.inPeriod(period);
    int errors = (int) found.stream().filter(v -> v.severity() == Severity.ERROR).count();
    Instant from = period.getStartDate().atStartOfDay(settings.zone()).toInstant();
    Instant to = period.getEndDate().plusDays(1).atStartOfDay(settings.zone()).toInstant();
    List<CrewHours> crew =
        queries.crewTotals(periodId, from, to).stream()
            .map(
                t ->
                    new CrewHours(
                        t.crewMemberId(),
                        t.employeeNo(),
                        t.fullName(),
                        t.assignments(),
                        t.flightMinutes()))
            .toList();
    return new PeriodSummaryResponse(
        period.getId(),
        period.getStatus(),
        slots.pairings(),
        new SlotCounts(slots.required(), slots.filled()),
        errors,
        found.size() - errors,
        crew);
  }
}
