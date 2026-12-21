package com.aerodemo.roster.rules.testing;

import com.aerodemo.roster.rules.CredentialType;
import com.aerodemo.roster.rules.DutyOffsets;
import com.aerodemo.roster.rules.RoleGroup;
import com.aerodemo.roster.rules.RulesConfig;
import com.aerodemo.roster.rules.WeekMode;
import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * The PRD 10 default configuration, written out for tests. Production reads the same values from
 * {@code roster.rules.*}; tests use this copy so they do not depend on Spring.
 */
public final class TestRules {

  private TestRules() {}

  public static RulesConfig defaults() {
    return withWeekMode(WeekMode.ROLLING_7_DAYS);
  }

  /** Defaults with other flight time limits, for rules tested with small numbers. */
  public static RulesConfig withFlightTime(RulesConfig.FlightTime flightTime) {
    RulesConfig d = defaults();
    return new RulesConfig(
        d.duty(),
        flightTime,
        d.fdpMax(),
        d.rest(),
        d.weeklyFree(),
        d.credentials(),
        d.warnThresholdPercent(),
        d.requireFullComplement());
  }

  /** Defaults with another monthly limit. */
  public static RulesConfig withMonthLimit(Duration limit) {
    RulesConfig.FlightTime f = defaults().flightTime();
    return withFlightTime(
        new RulesConfig.FlightTime(
            f.appliesTo(), f.max24h(), f.max7d(), f.weekMode(), limit, f.maxCalendarYear()));
  }

  /** Defaults with another FDP limit. */
  public static RulesConfig withFdpMax(Duration limit) {
    RulesConfig d = defaults();
    return new RulesConfig(
        d.duty(),
        d.flightTime(),
        limit,
        d.rest(),
        d.weeklyFree(),
        d.credentials(),
        d.warnThresholdPercent(),
        d.requireFullComplement());
  }

  public static RulesConfig withWeekMode(WeekMode mode) {
    return new RulesConfig(
        new DutyOffsets(Duration.ofMinutes(60), Duration.ofMinutes(75), Duration.ofMinutes(30)),
        new RulesConfig.FlightTime(
            Set.of(RoleGroup.COCKPIT),
            Duration.ofHours(9),
            Duration.ofHours(30),
            mode,
            Duration.ofHours(110),
            Duration.ofHours(1050)),
        Duration.ofHours(14),
        new RulesConfig.Rest(
            Duration.ofHours(9), Duration.ofHours(8), Duration.ofHours(9), Duration.ofHours(10)),
        new RulesConfig.WeeklyFree(Duration.ofHours(24), 7),
        new RulesConfig.Credentials(
            30,
            List.of(
                CredentialType.LICENSE, CredentialType.MEDICAL, CredentialType.RECURRENT_TRAINING),
            List.of(CredentialType.MEDICAL, CredentialType.SEP_TRAINING)),
        90,
        true);
  }
}
