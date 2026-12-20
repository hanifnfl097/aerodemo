package com.aerodemo.roster.api.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** UTC clock that tests set and move forward (PRD 21.3: profile test uses a fixed Clock). */
public final class MutableClock extends Clock {

  /** 5 January 2027 10:15 in Jakarta, inside the demo period of January 2027. */
  public static final Instant START = Instant.parse("2027-01-05T03:15:00Z");

  private volatile Instant now = START;

  public void reset() {
    now = START;
  }

  public void advance(Duration duration) {
    now = now.plus(duration);
  }

  public void set(Instant instant) {
    now = instant;
  }

  @Override
  public ZoneId getZone() {
    return ZoneOffset.UTC;
  }

  @Override
  public Clock withZone(ZoneId zone) {
    throw new UnsupportedOperationException("Code must stay in UTC and convert explicitly");
  }

  @Override
  public Instant instant() {
    return now;
  }
}
