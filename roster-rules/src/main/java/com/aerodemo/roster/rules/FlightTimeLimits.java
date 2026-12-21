package com.aerodemo.roster.rules;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Flight time used and left against R01 to R04 for one crew member, measured the way the rules
 * measure it: rolling windows by intersection, calendar month and year by departure (plus the
 * year's baseline). Used to rank candidates and, in M4, for {@code /limits}.
 */
public final class FlightTimeLimits {

  /** Usage of one limit in one window. */
  public record Usage(
      String code, Duration used, Duration limit, Instant windowStart, Instant windowEnd) {

    public Duration remaining() {
      return limit.minus(used);
    }
  }

  private FlightTimeLimits() {}

  /**
   * Usage of the four limits for windows ending at {@code end}: 24 hours and 7 days (or the
   * calendar week) before it, and the calendar month and year holding the instant just before it.
   * Empty when the crew member's group has no flight time limits.
   */
  public static List<Usage> at(
      Crew crew, Collection<Leg> legs, RulesConfig config, ZoneId zone, Instant end) {
    RulesConfig.FlightTime limits = config.flightTime();
    if (!limits.appliesTo(crew.roleGroup())) {
      return List.of();
    }
    List<Usage> usages = new ArrayList<>(4);
    Instant dayStart = end.minus(Duration.ofHours(24));
    usages.add(
        new Usage(
            "FLIGHT_TIME_24H",
            FlightTimes.in(legs, dayStart, end),
            limits.max24h(),
            dayStart,
            end));
    ZonedDateTime last = end.minusNanos(1).atZone(zone);
    if (limits.weekMode() == WeekMode.ROLLING_7_DAYS) {
      Instant weekStart = end.minus(Duration.ofDays(7));
      usages.add(
          new Usage(
              "FLIGHT_TIME_7D",
              FlightTimes.in(legs, weekStart, end),
              limits.max7d(),
              weekStart,
              end));
    } else {
      LocalDate monday =
          last.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
      Instant from = monday.atStartOfDay(zone).toInstant();
      Instant to = monday.plusWeeks(1).atStartOfDay(zone).toInstant();
      usages.add(
          new Usage("FLIGHT_TIME_7D", departingIn(legs, from, to), limits.max7d(), from, to));
    }
    YearMonth month = YearMonth.from(last);
    Instant monthStart = month.atDay(1).atStartOfDay(zone).toInstant();
    Instant monthEnd = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
    usages.add(
        new Usage(
            "FLIGHT_TIME_MONTH",
            departingIn(legs, monthStart, monthEnd),
            limits.maxCalendarMonth(),
            monthStart,
            monthEnd));
    int year = last.getYear();
    Instant yearStart = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant();
    Instant yearEnd = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant();
    Duration baseline = crew.baselineFlightTimeByYear().getOrDefault(year, Duration.ZERO);
    usages.add(
        new Usage(
            "FLIGHT_TIME_YEAR",
            departingIn(legs, yearStart, yearEnd).plus(baseline),
            limits.maxCalendarYear(),
            yearStart,
            yearEnd));
    return List.copyOf(usages);
  }

  private static Duration departingIn(Collection<Leg> legs, Instant from, Instant to) {
    return FlightTimes.total(
        legs.stream()
            .filter(l -> !l.departure().isBefore(from) && l.departure().isBefore(to))
            .toList());
  }
}
