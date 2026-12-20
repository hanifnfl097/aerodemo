package com.aerodemo.roster.api.archfixtures;

import java.time.Clock;

/** Fixture: the one sanctioned place that may read the system clock. */
public class ClockConfig {

  public Clock clock() {
    return Clock.systemUTC();
  }
}
