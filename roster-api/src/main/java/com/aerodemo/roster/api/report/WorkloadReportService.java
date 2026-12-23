package com.aerodemo.roster.api.report;

import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.report.ReportDtos.CrewWorkload;
import com.aerodemo.roster.api.report.ReportDtos.PositionWorkload;
import com.aerodemo.roster.api.report.ReportDtos.WorkloadReport;
import com.aerodemo.roster.persistence.roster.PeriodSummaryQueries;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.Absence;
import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Duty;
import com.aerodemo.roster.rules.DutyCalculator;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RosterSnapshot;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code GET /reports/workload} (PRD 13.12). Every duty comes from the rule engine's {@link
 * DutyCalculator}, so the numbers match the rules. The columns PRD 13.12 names without defining are
 * defined in ADR 0002:
 *
 * <ul>
 *   <li>{@code flightMinutes}: block time of the legs of the period's pairings;
 *   <li>{@code dutyDays}: calendar dates (calendar zone) a duty touches;
 *   <li>{@code fdpMinutes}: sum of the duties' flight duty periods;
 *   <li>{@code layoverNights}: nights between two duties of one pairing, i.e. away from base;
 *   <li>{@code daysOff}: dates of the period without a duty and without an absence.
 * </ul>
 */
@Service
public class WorkloadReportService {

  private final RosterPeriodRepository periods;
  private final RuleInputLoader loader;
  private final PeriodSummaryQueries queries;
  private final RuleSettings settings;

  WorkloadReportService(
      RosterPeriodRepository periods,
      RuleInputLoader loader,
      PeriodSummaryQueries queries,
      RuleSettings settings) {
    this.periods = periods;
    this.loader = loader;
    this.queries = queries;
    this.settings = settings;
  }

  @Transactional(readOnly = true)
  public WorkloadReport workload(UUID periodId) {
    RosterPeriod period = periods.findById(periodId).orElseThrow(ApiException::notFound);
    ZoneId zone = settings.zone();
    RosterSnapshot snapshot = loader.load(periodId, List.of(), List.of(), zone);
    Map<UUID, UUID> periodOf =
        queries.periodOfPairings(
            snapshot.assignments().stream().map(Assignment::pairingId).distinct().toList());
    List<Assignment> inPeriod =
        snapshot.assignments().stream()
            .filter(a -> periodId.equals(periodOf.get(a.pairingId())))
            .toList();

    List<CrewWorkload> rows = new ArrayList<>();
    for (Crew crew :
        snapshot.crew().values().stream()
            .filter(c -> c.active() || inPeriod.stream().anyMatch(a -> a.crewId().equals(c.id())))
            .sorted(Comparator.comparing(Crew::employeeNo))
            .toList()) {
      List<Assignment> own = inPeriod.stream().filter(a -> a.crewId().equals(crew.id())).toList();
      rows.add(row(crew, own, snapshot, period, zone));
    }
    return new WorkloadReport(
        period.getId(),
        period.getName(),
        period.getStartDate(),
        period.getEndDate(),
        rows,
        positions(rows));
  }

  private CrewWorkload row(
      Crew crew, List<Assignment> own, RosterSnapshot snapshot, RosterPeriod period, ZoneId zone) {
    Duration flight = Duration.ZERO;
    Duration fdp = Duration.ZERO;
    int layovers = 0;
    Set<LocalDate> dutyDates = new HashSet<>();
    for (Assignment assignment : own) {
      Pairing pairing = snapshot.pairings().get(assignment.pairingId());
      List<Duty> duties =
          DutyCalculator.duties(
              pairing, crew.roleGroup(), settings.config().duty(), assignment.id());
      for (int i = 0; i < duties.size(); i++) {
        Duty duty = duties.get(i);
        flight = flight.plus(duty.flightTime());
        fdp = fdp.plus(duty.fdp());
        dutyDates.addAll(datesTouched(duty.report(), duty.release(), zone));
        if (i > 0) {
          layovers +=
              (int)
                  ChronoUnit.DAYS.between(
                      LocalDate.ofInstant(duties.get(i - 1).release(), zone),
                      LocalDate.ofInstant(duty.report(), zone));
        }
      }
    }
    Set<LocalDate> busy = new HashSet<>(dutyDates);
    for (Absence absence : crew.absences()) {
      absence.startDate().datesUntil(absence.endDate().plusDays(1)).forEach(busy::add);
    }
    LocalDate start = period.getStartDate();
    LocalDate end = period.getEndDate();
    int daysOff =
        (int) start.datesUntil(end.plusDays(1)).filter(date -> !busy.contains(date)).count();
    return new CrewWorkload(
        crew.id(),
        crew.employeeNo(),
        crew.fullName(),
        crew.position(),
        flight.toMinutes(),
        dutyDates.size(),
        fdp.toMinutes(),
        layovers,
        daysOff);
  }

  /** Dates in {@code zone} that {@code [from, to)} overlaps. */
  private static List<LocalDate> datesTouched(Instant from, Instant to, ZoneId zone) {
    LocalDate first = LocalDate.ofInstant(from, zone);
    LocalDate last = LocalDate.ofInstant(to.minusNanos(1), zone);
    return first.datesUntil(last.plusDays(1)).toList();
  }

  /** Per position, in enum order: spread of flightMinutes over that position's crew. */
  static List<PositionWorkload> positions(List<CrewWorkload> rows) {
    List<PositionWorkload> result = new ArrayList<>();
    for (Position position : Position.values()) {
      long[] minutes =
          rows.stream()
              .filter(r -> r.position() == position)
              .mapToLong(CrewWorkload::flightMinutes)
              .toArray();
      if (minutes.length == 0) {
        continue;
      }
      double mean = java.util.Arrays.stream(minutes).average().orElse(0);
      double variance =
          java.util.Arrays.stream(minutes).mapToDouble(m -> (m - mean) * (m - mean)).sum()
              / minutes.length;
      result.add(
          new PositionWorkload(
              position,
              minutes.length,
              java.util.Arrays.stream(minutes).min().orElse(0),
              java.util.Arrays.stream(minutes).max().orElse(0),
              round(mean),
              round(Math.sqrt(variance))));
    }
    return result;
  }

  private static double round(double value) {
    return Math.round(value * 100) / 100.0;
  }
}
