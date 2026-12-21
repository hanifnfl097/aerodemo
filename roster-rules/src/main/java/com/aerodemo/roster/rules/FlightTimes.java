package com.aerodemo.roster.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;

/** Shared helper of PRD 10: flight time of legs inside a window. */
public final class FlightTimes {

  private FlightTimes() {}

  /** Sum of each leg's {@code [departure, arrival)} intersected with {@code [from, to)}. */
  public static Duration in(Collection<Leg> legs, Instant from, Instant to) {
    Duration total = Duration.ZERO;
    for (Leg leg : legs) {
      Instant start = leg.departure().isAfter(from) ? leg.departure() : from;
      Instant end = leg.arrival().isBefore(to) ? leg.arrival() : to;
      if (start.isBefore(end)) {
        total = total.plus(Duration.between(start, end));
      }
    }
    return total;
  }

  /** Sum of the full block time of the legs. */
  public static Duration total(Collection<Leg> legs) {
    Duration total = Duration.ZERO;
    for (Leg leg : legs) {
      total = total.plus(Duration.between(leg.departure(), leg.arrival()));
    }
    return total;
  }
}
