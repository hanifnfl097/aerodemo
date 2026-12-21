package com.aerodemo.roster.rules.testing;

import java.time.Clock;

/** Fixed clock at 1 January 2027 00:00 WIB, for code that takes an injected Clock. */
public final class TestClock {

  private TestClock() {}

  public static Clock fixed() {
    return Clock.fixed(Wib.jan(1, 0, 0), Wib.ZONE);
  }
}
