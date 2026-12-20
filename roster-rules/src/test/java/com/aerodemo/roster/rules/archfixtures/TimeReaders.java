package com.aerodemo.roster.rules.archfixtures;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Fixtures for the system-clock rule: one sanctioned reader and three forbidden ones. */
public final class TimeReaders {

  private TimeReaders() {}

  /** Allowed: time comes from the injected clock. */
  public static class ReadsInjectedClock {
    public Instant now(Clock clock) {
      return Instant.now(clock);
    }
  }

  /** Forbidden: Instant.now() reads the system clock. */
  public static class ReadsInstantNow {
    public Instant now() {
      return Instant.now();
    }
  }

  /** Forbidden: LocalDate.now(ZoneId) still reads the system clock. */
  public static class ReadsLocalDateNowWithZone {
    public LocalDate today() {
      return LocalDate.now(ZoneId.of("Asia/Jakarta"));
    }
  }

  /** Forbidden: creating a system clock outside ClockConfig. */
  public static class CreatesSystemClock {
    public Clock clock() {
      return Clock.systemDefaultZone();
    }
  }
}
