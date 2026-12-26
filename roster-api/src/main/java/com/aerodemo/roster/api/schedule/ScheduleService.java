package com.aerodemo.roster.api.schedule;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ApiMessages;
import com.aerodemo.roster.api.schedule.ScheduleDtos.LimitUsage;
import com.aerodemo.roster.api.schedule.ScheduleDtos.LimitsResponse;
import com.aerodemo.roster.api.schedule.ScheduleDtos.ScheduleAbsence;
import com.aerodemo.roster.api.schedule.ScheduleDtos.ScheduleCrewmate;
import com.aerodemo.roster.api.schedule.ScheduleDtos.ScheduleDuty;
import com.aerodemo.roster.api.schedule.ScheduleDtos.ScheduleItem;
import com.aerodemo.roster.api.schedule.ScheduleDtos.ScheduleLeg;
import com.aerodemo.roster.api.schedule.ScheduleDtos.ScheduleResponse;
import com.aerodemo.roster.persistence.assignment.AssignmentRepository;
import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.roster.PeriodSummaryQueries;
import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.DutyCalculator;
import com.aerodemo.roster.rules.FlightTimeLimits;
import com.aerodemo.roster.rules.Leg;
import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.RosterSnapshot;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Schedule and flight time limits of one crew member (PRD 13.6). Crew see their own data from
 * released periods only (PUBLISHED or ARCHIVED, ADR 0002); ADMIN and SCHEDULER see every period,
 * DRAFT included. The numbers come from the rule engine's own calculators, so they match the rules.
 */
@Service
public class ScheduleService {

  /** Longest {@code from}..{@code to} range of one schedule request, both ends included. */
  static final int MAX_RANGE_DAYS = 92;

  static final Set<PeriodStatus> RELEASED =
      EnumSet.of(PeriodStatus.PUBLISHED, PeriodStatus.ARCHIVED);
  static final Set<PeriodStatus> ALL = EnumSet.allOf(PeriodStatus.class);

  private static final Locale INDONESIAN = Locale.forLanguageTag("id");

  private final RuleInputLoader loader;
  private final RuleSettings settings;
  private final CrewMemberRepository crewMembers;
  private final AssignmentRepository assignments;
  private final PeriodSummaryQueries queries;
  private final ApiMessages messages;
  private final Clock clock;

  ScheduleService(
      RuleInputLoader loader,
      RuleSettings settings,
      CrewMemberRepository crewMembers,
      AssignmentRepository assignments,
      PeriodSummaryQueries queries,
      ApiMessages messages,
      Clock clock) {
    this.loader = loader;
    this.settings = settings;
    this.crewMembers = crewMembers;
    this.assignments = assignments;
    this.queries = queries;
    this.messages = messages;
    this.clock = clock;
  }

  /** Released periods only, for the crew member's own view. */
  @Transactional(readOnly = true)
  public ScheduleResponse ownSchedule(UUID crewMemberId, LocalDate from, LocalDate to) {
    return schedule(requireLinked(crewMemberId), from, to, RELEASED);
  }

  /**
   * Every period, DRAFT included, for ADMIN and SCHEDULER. A crew member gets their own schedule as
   * on {@code /me} and NOT_FOUND for anyone else's (PRD 14 item 4, ADR 0002).
   */
  @Transactional(readOnly = true)
  public ScheduleResponse crewSchedule(
      UUID crewMemberId, LocalDate from, LocalDate to, CurrentUser caller) {
    return schedule(requireVisible(crewMemberId, caller), from, to, statusesFor(caller));
  }

  @Transactional(readOnly = true)
  public LimitsResponse ownLimits(UUID crewMemberId, LocalDate asOf) {
    return limits(requireLinked(crewMemberId), asOf, RELEASED);
  }

  /** As {@link #crewSchedule}: all periods for staff, own and released only for crew. */
  @Transactional(readOnly = true)
  public LimitsResponse crewLimits(UUID crewMemberId, LocalDate asOf, CurrentUser caller) {
    return limits(requireVisible(crewMemberId, caller), asOf, statusesFor(caller));
  }

  private static Set<PeriodStatus> statusesFor(CurrentUser caller) {
    return caller.isCrew() ? RELEASED : ALL;
  }

  private ScheduleResponse schedule(
      UUID crewId, LocalDate requestedFrom, LocalDate requestedTo, Set<PeriodStatus> statuses) {
    ZoneId zone = settings.zone();
    YearMonth month = YearMonth.from(requestedFrom != null ? requestedFrom : today(requestedTo));
    LocalDate from = requestedFrom != null ? requestedFrom : month.atDay(1);
    LocalDate to = requestedTo != null ? requestedTo : YearMonth.from(from).atEndOfMonth();
    if (to.isBefore(from)) {
      throw ApiException.invalid("to", "toBeforeFrom");
    }
    if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_RANGE_DAYS) {
      throw ApiException.invalid("to", "rangeTooLong");
    }
    Instant start = from.atStartOfDay(zone).toInstant();
    Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
    RosterSnapshot snapshot = loader.loadForCrew(List.of(crewId), start, end, statuses);
    Crew crew = snapshot.crew().get(crewId);
    Map<UUID, UUID> periodOf =
        queries.periodOfPairings(
            snapshot.assignments().stream().map(Assignment::pairingId).toList());
    List<Assignment> own =
        snapshot.assignments().stream()
            .filter(a -> a.crewId().equals(crewId))
            .sorted(Comparator.comparing(a -> snapshot.pairings().get(a.pairingId()).spanStart()))
            .toList();
    Map<UUID, List<ScheduleCrewmate>> crewmates =
        crewmates(own.stream().map(Assignment::pairingId).toList(), crewId);
    List<ScheduleItem> items =
        own.stream()
            .map(
                a ->
                    item(
                        a,
                        snapshot.pairings().get(a.pairingId()),
                        crew,
                        periodOf,
                        crewmates.getOrDefault(a.pairingId(), List.of())))
            .toList();
    List<ScheduleAbsence> absences =
        crew.absences().stream()
            .filter(a -> !a.endDate().isBefore(from) && !a.startDate().isAfter(to))
            .sorted(Comparator.comparing(a -> a.startDate()))
            .map(a -> new ScheduleAbsence(a.type(), a.startDate(), a.endDate()))
            .toList();
    return new ScheduleResponse(crewId, from, to, items, absences);
  }

  /**
   * The other crew on each pairing (ADR 0002 item 86): position, number and name only, ordered by
   * position then number. One query for the assignments and one for the crew members.
   */
  private Map<UUID, List<ScheduleCrewmate>> crewmates(List<UUID> pairingIds, UUID crewId) {
    if (pairingIds.isEmpty()) {
      return Map.of();
    }
    List<com.aerodemo.roster.persistence.assignment.Assignment> others =
        assignments.findByPairingIdIn(pairingIds).stream()
            .filter(a -> !a.getCrewMemberId().equals(crewId))
            .toList();
    Map<UUID, CrewMember> members =
        crewMembers
            .findAllById(
                others.stream()
                    .map(com.aerodemo.roster.persistence.assignment.Assignment::getCrewMemberId)
                    .collect(Collectors.toSet()))
            .stream()
            .collect(Collectors.toMap(CrewMember::getId, Function.identity()));
    return others.stream()
        .map(
            a -> {
              CrewMember member = members.get(a.getCrewMemberId());
              return Map.entry(
                  a.getPairingId(),
                  new ScheduleCrewmate(
                      a.getPosition(), member.getEmployeeNo(), member.getFullName()));
            })
        .sorted(
            Comparator.comparing((Map.Entry<UUID, ScheduleCrewmate> e) -> e.getValue().position())
                .thenComparing(e -> e.getValue().employeeNo()))
        .collect(
            Collectors.groupingBy(
                Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
  }

  private ScheduleItem item(
      Assignment a,
      Pairing pairing,
      Crew crew,
      Map<UUID, UUID> periodOf,
      List<ScheduleCrewmate> crewmates) {
    List<ScheduleDuty> duties =
        DutyCalculator.duties(pairing, crew.roleGroup(), settings.config().duty(), a.id()).stream()
            .map(
                d ->
                    new ScheduleDuty(
                        d.dutyNo(),
                        d.report(),
                        d.release(),
                        d.fdp().toMinutes(),
                        d.flightTime().toMinutes(),
                        d.legs().stream()
                            .map(
                                l ->
                                    new ScheduleLeg(
                                        l.flightNo(),
                                        l.origin(),
                                        l.destination(),
                                        l.departure(),
                                        l.arrival()))
                            .toList()))
            .toList();
    return new ScheduleItem(
        a.id(),
        pairing.id(),
        pairing.code(),
        periodOf.get(pairing.id()),
        a.position(),
        duties,
        crewmates);
  }

  /**
   * R01 to R04 at the end of day {@code asOf}: rolling windows ending then, calendar month and year
   * holding {@code asOf} (PRD 13.6). Legs are loaded from far enough back for the 7-day window and
   * the start of the year, and up to the end of the year (or the calendar week, if later).
   */
  private LimitsResponse limits(UUID crewId, LocalDate requestedAsOf, Set<PeriodStatus> statuses) {
    ZoneId zone = settings.zone();
    LocalDate asOf = requestedAsOf != null ? requestedAsOf : today(null);
    Instant end = asOf.plusDays(1).atStartOfDay(zone).toInstant();
    Instant yearStart = LocalDate.of(asOf.getYear(), 1, 1).atStartOfDay(zone).toInstant();
    Instant yearEnd = LocalDate.of(asOf.getYear() + 1, 1, 1).atStartOfDay(zone).toInstant();
    Instant loadFrom = min(yearStart, end.minus(Duration.ofDays(8)));
    Instant loadTo = max(yearEnd, end.plus(Duration.ofDays(8)));
    RosterSnapshot snapshot = loader.loadForCrew(List.of(crewId), loadFrom, loadTo, statuses);
    Crew crew = snapshot.crew().get(crewId);
    List<Leg> legs =
        snapshot.assignments().stream()
            .filter(a -> a.crewId().equals(crewId))
            .flatMap(a -> snapshot.pairings().get(a.pairingId()).legs().stream())
            .toList();
    List<LimitUsage> usages =
        FlightTimeLimits.at(crew, legs, settings.config(), zone, end).stream()
            .map(
                u ->
                    new LimitUsage(
                        u.code(),
                        label(u.code(), asOf),
                        u.used().toMinutes(),
                        u.limit().toMinutes(),
                        u.remaining().toMinutes(),
                        u.windowStart(),
                        u.windowEnd()))
            .toList();
    return new LimitsResponse(
        crewId, asOf, settings.config().flightTime().appliesTo(crew.roleGroup()), usages);
  }

  private String label(String code, LocalDate asOf) {
    return switch (code) {
      case "FLIGHT_TIME_7D" ->
          messages.text(
              "limits." + code + "." + settings.config().flightTime().weekMode(), Map.of());
      case "FLIGHT_TIME_MONTH" ->
          messages.text(
              "limits." + code,
              Map.of(
                  "month", asOf.getMonth().getDisplayName(TextStyle.FULL, INDONESIAN),
                  "year", asOf.getYear()));
      case "FLIGHT_TIME_YEAR" -> messages.text("limits." + code, Map.of("year", asOf.getYear()));
      default -> messages.text("limits." + code, Map.of());
    };
  }

  /** Today in the calendar zone; with only {@code to} given, the month of {@code to}. */
  private LocalDate today(LocalDate to) {
    return to != null ? to : LocalDate.ofInstant(clock.instant(), settings.zone());
  }

  private static UUID requireLinked(UUID crewMemberId) {
    if (crewMemberId == null) {
      throw ApiException.notFound();
    }
    return crewMemberId;
  }

  private UUID requireVisible(UUID crewMemberId, CurrentUser caller) {
    if (!caller.canSeeCrew(crewMemberId) || !crewMembers.existsById(crewMemberId)) {
      throw ApiException.notFound();
    }
    return crewMemberId;
  }

  private static Instant min(Instant a, Instant b) {
    return a.isBefore(b) ? a : b;
  }

  private static Instant max(Instant a, Instant b) {
    return a.isAfter(b) ? a : b;
  }
}
