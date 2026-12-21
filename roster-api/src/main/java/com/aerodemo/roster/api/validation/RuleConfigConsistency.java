package com.aerodemo.roster.api.validation;

import com.aerodemo.roster.rules.DutyOffsets;
import com.aerodemo.roster.rules.RulesConfig;
import java.time.Duration;

/**
 * Checks across configuration groups that no single {@code @ConfigurationProperties} record can see
 * (ADR 0002 item 39). Run once at startup so an inconsistent deployment fails fast.
 */
final class RuleConfigConsistency {

  private RuleConfigConsistency() {}

  /**
   * Shortest gap between two duties of one pairing that still leaves each crew group its minimum
   * rest: report offset of the next duty plus release offset of the previous one plus the rest.
   */
  static Duration minimumLayover(RulesConfig config) {
    DutyOffsets duty = config.duty();
    Duration cockpit = config.rest().minCockpit().plus(duty.reportCockpit());
    Duration cabin = config.rest().minCabin().plus(duty.reportCabin());
    return (cockpit.compareTo(cabin) >= 0 ? cockpit : cabin).plus(duty.release());
  }

  /** Fails when {@code roster.pairing.min-layover-gap} would allow pairings no crew may fly. */
  static void requireLayoverCoversRest(Duration minLayoverGap, RulesConfig config) {
    Duration required = minimumLayover(config);
    if (minLayoverGap.compareTo(required) < 0) {
      throw new IllegalStateException(
          "roster.pairing.min-layover-gap is "
              + minLayoverGap
              + " but minimum rest plus report and release offsets needs "
              + required
              + "; pairings at the minimum gap could never be crewed");
    }
  }
}
