package com.aerodemo.roster.rules;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * R02: flight time within 7 days, rolling (168 hours) or per Monday-to-Sunday week in the calendar
 * zone. Totals above the warning threshold but within the limit give LIMIT_NEARLY_REACHED; a group
 * of overlapping windows yields one violation, an ERROR when any of its windows exceeds the limit.
 */
public final class FlightTime7dRule implements Rule {

  @Override
  public String id() {
    return "R02";
  }

  @Override
  public List<Violation> evaluate(RuleInput input) {
    RulesConfig config = input.config();
    RulesConfig.FlightTime flightTime = config.flightTime();
    List<Violation> violations = new ArrayList<>();
    for (Crew crew : input.crewToEvaluate()) {
      if (!flightTime.appliesTo(crew.roleGroup())) {
        continue;
      }
      CrewSchedule schedule = input.scheduleOf(crew);
      List<WindowMerger.Window> worst =
          flightTime.weekMode() == WeekMode.ROLLING_7_DAYS
              ? WindowMerger.worstPerGroup(
                  RollingFlightTime.windowsAbove(
                      schedule.legs(),
                      Duration.ofDays(7),
                      RollingFlightTime.warnThreshold(
                          flightTime.max7d(), config.warnThresholdPercent())))
              : calendarWeeks(schedule, input);
      for (WindowMerger.Window window : worst) {
        violations.add(violation(input, schedule, window));
      }
    }
    return violations;
  }

  private List<WindowMerger.Window> calendarWeeks(CrewSchedule schedule, RuleInput input) {
    Map<LocalDate, List<Leg>> byWeek = new TreeMap<>();
    for (Leg leg : schedule.legs()) {
      LocalDate monday =
          leg.departure()
              .atZone(input.zone())
              .toLocalDate()
              .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
      byWeek.computeIfAbsent(monday, m -> new ArrayList<>()).add(leg);
    }
    Duration limit = input.config().flightTime().max7d();
    List<WindowMerger.Window> windows = new ArrayList<>();
    byWeek.forEach(
        (monday, legs) -> {
          Duration total = FlightTimes.total(legs);
          if (RollingFlightTime.above(total, limit, input.config().warnThresholdPercent())) {
            Instant start = monday.atStartOfDay(input.zone()).toInstant();
            Instant end = monday.plusWeeks(1).atStartOfDay(input.zone()).toInstant();
            windows.add(new WindowMerger.Window(start, end, total));
          }
        });
    return windows;
  }

  private Violation violation(RuleInput input, CrewSchedule schedule, WindowMerger.Window window) {
    RulesConfig.FlightTime config = input.config().flightTime();
    String windowText = Fmt.windowText(config.weekMode());
    String from = Fmt.dateTime(window.start(), input.zone());
    String to = Fmt.dateTime(window.end(), input.zone());
    List<CrewSchedule.Item> items = schedule.itemsFlyingIn(window.start(), window.end());
    if (window.value().compareTo(config.max7d()) > 0) {
      return ViolationBuilder.of("FLIGHT_TIME_7D_EXCEEDED", Severity.ERROR, id())
          .crew(schedule.crew())
          .items(items)
          .window(window.start(), window.end())
          .hours(window.value(), config.max7d())
          .param("windowText", windowText)
          .param("from", from)
          .param("to", to)
          .build();
    }
    return RollingFlightTime.nearlyReached(
            id(),
            schedule.crew(),
            window.value(),
            config.max7d(),
            "jam terbang " + windowText + " (" + from + " sampai " + to + ")")
        .items(items)
        .window(window.start(), window.end())
        .build();
  }
}
