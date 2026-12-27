package com.aerodemo.roster.api.report;

import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ApiMessages;
import com.aerodemo.roster.persistence.roster.PeriodSummaryQueries;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import com.aerodemo.roster.persistence.roster.RosterPeriodRepository;
import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Duty;
import com.aerodemo.roster.rules.DutyCalculator;
import com.aerodemo.roster.rules.Leg;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.RosterSnapshot;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code GET /reports/roster.csv} (ADR 0002 item 87): one row per assignment of a period's active
 * pairings, any period status. Report and release come from the rule engine's {@link
 * DutyCalculator} for the slot's role group, so they match the duty card and the workload report.
 * Times are shown in the calendar zone; the file starts with a UTF-8 BOM so spreadsheets read the
 * names correctly.
 */
@Service
public class RosterCsvExportService {

  private static final List<String> COLUMNS =
      List.of(
          "pairingCode",
          "report",
          "release",
          "route",
          "aircraftType",
          "position",
          "employeeNo",
          "fullName",
          "flightMinutes");
  private static final DateTimeFormatter LOCAL_TIME =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

  private final RosterPeriodRepository periods;
  private final RuleInputLoader loader;
  private final PeriodSummaryQueries queries;
  private final RuleSettings settings;
  private final ApiMessages messages;

  RosterCsvExportService(
      RosterPeriodRepository periods,
      RuleInputLoader loader,
      PeriodSummaryQueries queries,
      RuleSettings settings,
      ApiMessages messages) {
    this.periods = periods;
    this.loader = loader;
    this.queries = queries;
    this.settings = settings;
    this.messages = messages;
  }

  /** A CSV file and its download name. */
  public record Export(String fileName, String content) {}

  private record Row(
      Instant report,
      String pairingCode,
      int positionOrder,
      String employeeNo,
      List<String> cells) {}

  @Transactional(readOnly = true)
  public Export export(UUID periodId) {
    RosterPeriod period = periods.findById(periodId).orElseThrow(ApiException::notFound);
    ZoneId zone = settings.zone();
    RosterSnapshot snapshot = loader.load(periodId, List.of(), List.of(), zone);
    Map<UUID, UUID> periodOf =
        queries.periodOfPairings(
            snapshot.assignments().stream().map(Assignment::pairingId).distinct().toList());

    String rows =
        snapshot.assignments().stream()
            .filter(a -> periodId.equals(periodOf.get(a.pairingId())))
            .map(a -> row(a, snapshot, zone))
            .sorted(
                Comparator.comparing(Row::report)
                    .thenComparing(Row::pairingCode)
                    .thenComparingInt(Row::positionOrder)
                    .thenComparing(Row::employeeNo))
            .map(row -> CsvWriter.row(row.cells()))
            .collect(Collectors.joining());
    String header =
        CsvWriter.row(
            COLUMNS.stream().map(c -> messages.text("rosterCsv.column." + c, Map.of())).toList());
    String fileName = "roster-" + period.getStartDate() + "-" + period.getEndDate() + ".csv";
    return new Export(fileName, "\uFEFF" + header + rows);
  }

  private Row row(Assignment assignment, RosterSnapshot snapshot, ZoneId zone) {
    Pairing pairing = snapshot.pairings().get(assignment.pairingId());
    Crew crew = snapshot.crew().get(assignment.crewId());
    List<Duty> duties =
        DutyCalculator.duties(
            pairing, assignment.position().roleGroup(), settings.config().duty(), assignment.id());
    Instant report = duties.getFirst().report();
    Instant release = duties.getLast().release();
    long flightMinutes =
        duties.stream().map(Duty::flightTime).reduce(Duration.ZERO, Duration::plus).toMinutes();
    String route =
        Stream.concat(
                Stream.of(pairing.legs().getFirst().origin()),
                pairing.legs().stream().map(Leg::destination))
            .collect(Collectors.joining("-"));
    List<String> cells =
        List.of(
            pairing.code(),
            LOCAL_TIME.format(report.atZone(zone)),
            LOCAL_TIME.format(release.atZone(zone)),
            route,
            pairing.aircraftTypeCode(),
            messages.text("position." + assignment.position().name(), Map.of()),
            crew.employeeNo(),
            crew.fullName(),
            Long.toString(flightMinutes));
    return new Row(
        report, pairing.code(), assignment.position().ordinal(), crew.employeeNo(), cells);
  }
}
