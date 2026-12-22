package com.aerodemo.roster.api.schedule;

import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ApiMessages;
import com.aerodemo.roster.persistence.crew.CrewAbsence;
import com.aerodemo.roster.persistence.crew.CrewAbsenceRepository;
import com.aerodemo.roster.persistence.reference.AirportRepository;
import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Duty;
import com.aerodemo.roster.rules.DutyCalculator;
import com.aerodemo.roster.rules.Leg;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RosterSnapshot;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.fortuna.ical4j.data.CalendarOutputter;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.property.CalScale;
import net.fortuna.ical4j.model.property.Description;
import net.fortuna.ical4j.model.property.DtEnd;
import net.fortuna.ical4j.model.property.DtStamp;
import net.fortuna.ical4j.model.property.DtStart;
import net.fortuna.ical4j.model.property.Location;
import net.fortuna.ical4j.model.property.Method;
import net.fortuna.ical4j.model.property.ProdId;
import net.fortuna.ical4j.model.property.Summary;
import net.fortuna.ical4j.model.property.Uid;
import net.fortuna.ical4j.model.property.XProperty;
import net.fortuna.ical4j.model.property.immutable.ImmutableVersion;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code GET /me/schedule.ics} (PRD 18.1): the logged-in crew member's duties from released periods
 * and their absences as an RFC 5545 calendar built with ical4j, which also folds lines, escapes
 * text and ends lines with CRLF.
 */
@Service
public class IcalExportService {

  /** Longest {@code from}..{@code to} range, both ends included (PRD 18.1). */
  static final int MAX_RANGE_DAYS = 366;

  static final String PRODID = "-//AeroDemo Airways//Crew Roster//ID";
  static final String UID_DOMAIN = "@aerodemo.example";

  private static final DateTimeFormatter LOCAL_TIME =
      DateTimeFormatter.ofPattern("dd MMM HH:mm", Locale.forLanguageTag("id"));

  /** Short position names for SUMMARY, as in PRD 18.1's example "P2701-014 FO: CGK-SUB-CGK". */
  private static final Map<Position, String> POSITION_CODES =
      Map.of(
          Position.CAPTAIN, "CPT",
          Position.FIRST_OFFICER, "FO",
          Position.PURSER, "PUR",
          Position.FLIGHT_ATTENDANT, "FA");

  /** Indonesian abbreviations of the zones the seed airports use; others print their id. */
  private static final Map<String, String> ZONE_NAMES =
      Map.of("Asia/Jakarta", "WIB", "Asia/Makassar", "WITA", "Asia/Jayapura", "WIT");

  /** The file and how to name it. */
  public record Export(String fileName, String content) {}

  private final RuleInputLoader loader;
  private final RuleSettings settings;
  private final CrewAbsenceRepository absences;
  private final AirportRepository airports;
  private final ApiMessages messages;
  private final Clock clock;

  IcalExportService(
      RuleInputLoader loader,
      RuleSettings settings,
      CrewAbsenceRepository absences,
      AirportRepository airports,
      ApiMessages messages,
      Clock clock) {
    this.loader = loader;
    this.settings = settings;
    this.absences = absences;
    this.airports = airports;
    this.messages = messages;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public Export export(UUID crewMemberId, LocalDate requestedFrom, LocalDate requestedTo) {
    if (crewMemberId == null) {
      throw ApiException.notFound();
    }
    ZoneId zone = settings.zone();
    LocalDate from =
        requestedFrom != null
            ? requestedFrom
            : YearMonth.from(
                    requestedTo != null ? requestedTo : LocalDate.ofInstant(clock.instant(), zone))
                .atDay(1);
    LocalDate to = requestedTo != null ? requestedTo : YearMonth.from(from).atEndOfMonth();
    if (to.isBefore(from)) {
      throw ApiException.invalid("to", "toBeforeFrom");
    }
    if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_RANGE_DAYS) {
      throw ApiException.invalid("to", "icalRangeTooLong");
    }

    Instant start = from.atStartOfDay(zone).toInstant();
    Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
    RosterSnapshot snapshot =
        loader.loadForCrew(List.of(crewMemberId), start, end, ScheduleService.RELEASED);
    Crew crew = snapshot.crew().get(crewMemberId);
    Map<String, ZoneId> airportZones =
        airports.findAll().stream()
            .collect(
                Collectors.toMap(
                    a -> a.getIataCode().trim(), a -> ZoneId.of(a.getTimezone()), (a, b) -> a));

    Calendar calendar = new Calendar();
    calendar.add(new ProdId(PRODID));
    calendar.add(ImmutableVersion.VERSION_2_0);
    calendar.add(new CalScale(CalScale.VALUE_GREGORIAN));
    calendar.add(new Method(Method.VALUE_PUBLISH));
    calendar.add(new XProperty("X-WR-CALNAME", "Jadwal AeroDemo"));
    calendar.add(new XProperty("X-WR-TIMEZONE", zone.getId()));

    Instant stamp = clock.instant().truncatedTo(ChronoUnit.SECONDS);
    snapshot.assignments().stream()
        .filter(a -> a.crewId().equals(crewMemberId))
        .sorted(Comparator.comparing(a -> snapshot.pairings().get(a.pairingId()).spanStart()))
        .forEach(
            a -> {
              Pairing pairing = snapshot.pairings().get(a.pairingId());
              for (Duty duty :
                  DutyCalculator.duties(
                      pairing, crew.roleGroup(), settings.config().duty(), a.id())) {
                calendar.add(dutyEvent(a, pairing, duty, airportZones, stamp));
              }
            });
    for (CrewAbsence absence : absences.findOverlapping(crewMemberId, from, to)) {
      calendar.add(absenceEvent(absence, stamp));
    }

    StringWriter out = new StringWriter();
    try {
      new CalendarOutputter().output(calendar, out);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return new Export(
        "jadwal-" + crew.employeeNo() + "-" + from + "-" + to + ".ics", out.toString());
  }

  private VEvent dutyEvent(
      Assignment assignment,
      Pairing pairing,
      Duty duty,
      Map<String, ZoneId> airportZones,
      Instant stamp) {
    List<Leg> legs = duty.legs();
    String route =
        legs.stream().map(Leg::origin).collect(Collectors.joining("-"))
            + "-"
            + legs.getLast().destination();
    String description =
        legs.stream()
            .map(
                leg ->
                    leg.flightNo()
                        + " "
                        + leg.origin()
                        + " "
                        + local(leg.departure(), airportZones.get(leg.origin()))
                        + " - "
                        + leg.destination()
                        + " "
                        + local(leg.arrival(), airportZones.get(leg.destination())))
            .collect(Collectors.joining("\n"));
    // false: no DTSTAMP from the system clock; the injected clock sets it below.
    VEvent event = new VEvent(false);
    event.add(new Uid(assignment.id() + "-d" + duty.dutyNo() + UID_DOMAIN));
    event.add(new DtStamp(stamp));
    event.add(new DtStart<>(duty.report()));
    event.add(new DtEnd<>(duty.release()));
    event.add(
        new Summary(
            pairing.code() + " " + POSITION_CODES.get(assignment.position()) + ": " + route));
    event.add(new Location(legs.getFirst().origin()));
    event.add(new Description(description));
    return event;
  }

  private VEvent absenceEvent(CrewAbsence absence, Instant stamp) {
    String label = messages.text("absenceType." + absence.getType().name(), Map.of());
    // false: no DTSTAMP from the system clock; the injected clock sets it below.
    VEvent event = new VEvent(false);
    event.add(new Uid(absence.getId() + UID_DOMAIN));
    event.add(new DtStamp(stamp));
    // All-day event: the end date is exclusive in RFC 5545.
    event.add(new DtStart<>(absence.getStartDate()));
    event.add(new DtEnd<>(absence.getEndDate().plusDays(1)));
    event.add(new Summary(Character.toUpperCase(label.charAt(0)) + label.substring(1)));
    return event;
  }

  private static String local(Instant instant, ZoneId zone) {
    ZoneId effective = zone != null ? zone : ZoneId.of("UTC");
    return LOCAL_TIME.format(instant.atZone(effective))
        + " "
        + ZONE_NAMES.getOrDefault(effective.getId(), effective.getId());
  }
}
