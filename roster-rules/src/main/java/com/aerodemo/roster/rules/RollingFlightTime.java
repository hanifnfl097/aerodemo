package com.aerodemo.roster.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Rolling-window flight time of R01 and R02 (PRD 10). Candidate windows start at each departure and
 * end at each arrival; flight time inside a window is the intersection of the legs with it.
 */
final class RollingFlightTime {

  private RollingFlightTime() {}

  /** Candidate windows whose flight time is strictly above {@code threshold}. */
  static List<WindowMerger.Window> windowsAbove(
      List<Leg> legs, Duration length, Duration threshold) {
    List<WindowMerger.Window> above = new ArrayList<>();
    for (Leg leg : legs) {
      add(above, legs, leg.departure(), leg.departure().plus(length), threshold);
      add(above, legs, leg.arrival().minus(length), leg.arrival(), threshold);
    }
    return above;
  }

  private static void add(
      List<WindowMerger.Window> into, List<Leg> legs, Instant from, Instant to, Duration min) {
    Duration total = FlightTimes.in(legs, from, to);
    if (total.compareTo(min) > 0) {
      into.add(new WindowMerger.Window(from, to, total));
    }
  }

  /** Threshold of {@code LIMIT_NEARLY_REACHED}: {@code percent} of the limit. */
  static Duration warnThreshold(Duration limit, int percent) {
    return Duration.ofSeconds(limit.toSeconds() * percent / 100);
  }

  static boolean above(Duration total, Duration limit, int percent) {
    return total.toSeconds() * 100 > limit.toSeconds() * percent;
  }

  /** Whole percent of the limit, rounded down. */
  static String percent(Duration total, Duration limit) {
    return String.valueOf(total.toSeconds() * 100 / limit.toSeconds());
  }

  /** LIMIT_NEARLY_REACHED of R02, R03 and R04. */
  static ViolationBuilder nearlyReached(
      String ruleId, Crew crew, Duration total, Duration limit, String scope) {
    return ViolationBuilder.of("LIMIT_NEARLY_REACHED", Severity.WARNING, ruleId)
        .crew(crew)
        .hours(total, limit)
        .param("percent", percent(total, limit))
        .param("scope", scope)
        .param("ruleId", ruleId);
  }
}
