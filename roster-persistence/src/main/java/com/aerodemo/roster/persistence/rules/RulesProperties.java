package com.aerodemo.roster.persistence.rules;

import com.aerodemo.roster.rules.CredentialType;
import com.aerodemo.roster.rules.DutyOffsets;
import com.aerodemo.roster.rules.RoleGroup;
import com.aerodemo.roster.rules.RulesConfig;
import com.aerodemo.roster.rules.WeekMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Rule limits of PRD 10 ({@code roster.rules.*}). The values in application.yml are the PRD
 * defaults and are not verified against regulation text (PRD 25).
 */
@Validated
@ConfigurationProperties(prefix = "roster.rules")
public record RulesProperties(
    @Valid @NotNull FlightTime flightTime,
    @Valid @NotNull Fdp fdp,
    @Valid @NotNull Rest rest,
    @Valid @NotNull WeeklyFree weeklyFree,
    @Valid @NotNull Credentials credentials,
    @Min(1) @Max(100) int warnThresholdPercent,
    @Valid @NotNull Publish publish) {

  public record FlightTime(
      @NotNull Set<RoleGroup> appliesTo,
      @NotNull Duration max24h,
      @NotNull Duration max7d,
      @NotNull WeekMode weekMode,
      @NotNull Duration maxCalendarMonth,
      @NotNull Duration maxCalendarYear) {}

  public record Fdp(@NotNull Duration max) {}

  public record Rest(
      @NotNull Duration minCockpit,
      @NotNull Duration minCabin,
      @NotNull Duration standardCabin,
      @NotNull Duration compensatoryCabin) {}

  public record WeeklyFree(@NotNull Duration minFreePeriod, @Min(1) int windowDays) {}

  public record Credentials(
      @Min(0) int warningDays,
      @NotNull List<CredentialType> requiredCockpit,
      @NotNull List<CredentialType> requiredCabin) {}

  public record Publish(boolean requireFullComplement) {}

  /** The rules module's configuration, with the duty offsets bound under {@code roster.duty}. */
  public RulesConfig toConfig(DutyOffsets duty) {
    return new RulesConfig(
        duty,
        new RulesConfig.FlightTime(
            flightTime.appliesTo(),
            flightTime.max24h(),
            flightTime.max7d(),
            flightTime.weekMode(),
            flightTime.maxCalendarMonth(),
            flightTime.maxCalendarYear()),
        fdp.max(),
        new RulesConfig.Rest(
            rest.minCockpit(), rest.minCabin(), rest.standardCabin(), rest.compensatoryCabin()),
        new RulesConfig.WeeklyFree(weeklyFree.minFreePeriod(), weeklyFree.windowDays()),
        new RulesConfig.Credentials(
            credentials.warningDays(), credentials.requiredCockpit(), credentials.requiredCabin()),
        warnThresholdPercent,
        publish.requireFullComplement());
  }
}
