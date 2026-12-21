package com.aerodemo.roster.rules;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Rule limits of PRD 10 ({@code roster.duty.*} and {@code roster.rules.*}). Every number the rules
 * compare against comes from here; none is written in rule code. Limits are inclusive: a value
 * equal to the limit does not violate it.
 */
public record RulesConfig(
    DutyOffsets duty,
    FlightTime flightTime,
    Duration fdpMax,
    Rest rest,
    WeeklyFree weeklyFree,
    Credentials credentials,
    int warnThresholdPercent,
    boolean requireFullComplement) {

  public RulesConfig {
    Objects.requireNonNull(duty, "duty");
    Objects.requireNonNull(flightTime, "flightTime");
    Objects.requireNonNull(fdpMax, "fdpMax");
    Objects.requireNonNull(rest, "rest");
    Objects.requireNonNull(weeklyFree, "weeklyFree");
    Objects.requireNonNull(credentials, "credentials");
    if (warnThresholdPercent < 1 || warnThresholdPercent > 100) {
      throw new IllegalArgumentException("warnThresholdPercent must be 1 to 100");
    }
  }

  /** R01 to R04. */
  public record FlightTime(
      Set<RoleGroup> appliesTo,
      Duration max24h,
      Duration max7d,
      WeekMode weekMode,
      Duration maxCalendarMonth,
      Duration maxCalendarYear) {

    public FlightTime {
      appliesTo = Set.copyOf(appliesTo);
      Objects.requireNonNull(max24h, "max24h");
      Objects.requireNonNull(max7d, "max7d");
      Objects.requireNonNull(weekMode, "weekMode");
      Objects.requireNonNull(maxCalendarMonth, "maxCalendarMonth");
      Objects.requireNonNull(maxCalendarYear, "maxCalendarYear");
    }

    public boolean appliesTo(RoleGroup group) {
      return appliesTo.contains(group);
    }
  }

  /** R06 and R07. */
  public record Rest(
      Duration minCockpit, Duration minCabin, Duration standardCabin, Duration compensatoryCabin) {

    public Rest {
      Objects.requireNonNull(minCockpit, "minCockpit");
      Objects.requireNonNull(minCabin, "minCabin");
      Objects.requireNonNull(standardCabin, "standardCabin");
      Objects.requireNonNull(compensatoryCabin, "compensatoryCabin");
    }
  }

  /** R08. */
  public record WeeklyFree(Duration minFreePeriod, int windowDays) {

    public WeeklyFree {
      Objects.requireNonNull(minFreePeriod, "minFreePeriod");
      if (windowDays < 1) {
        throw new IllegalArgumentException("windowDays must be positive");
      }
    }
  }

  /** R10: credential types each group must hold, and the warning horizon. */
  public record Credentials(
      int warningDays, List<CredentialType> requiredCockpit, List<CredentialType> requiredCabin) {

    public Credentials {
      requiredCockpit = List.copyOf(requiredCockpit);
      requiredCabin = List.copyOf(requiredCabin);
    }

    public List<CredentialType> requiredFor(RoleGroup group) {
      return group == RoleGroup.COCKPIT ? requiredCockpit : requiredCabin;
    }
  }
}
