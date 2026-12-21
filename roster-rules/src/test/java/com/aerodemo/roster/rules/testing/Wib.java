package com.aerodemo.roster.rules.testing;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Test times are written in WIB, as the PRD writes its scenarios, and turned into UTC here. */
public final class Wib {

  public static final ZoneId ZONE = ZoneId.of("Asia/Jakarta");

  private Wib() {}

  /** WIB wall-clock time on a day of January 2027. */
  public static Instant jan(int day, int hour, int minute) {
    return at(LocalDateTime.of(2027, 1, day, hour, minute));
  }

  public static Instant at(LocalDateTime wallClock) {
    return wallClock.atZone(ZONE).toInstant();
  }

  public static Instant startOf(LocalDate date) {
    return date.atStartOfDay(ZONE).toInstant();
  }
}
