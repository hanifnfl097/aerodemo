package com.aerodemo.roster.api.common;

import com.aerodemo.roster.rules.DutyOffsets;
import com.aerodemo.roster.rules.PairingLegRules;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Application settings under {@code roster.*} (PRD 5, 21.3). Values live in application.yml and can
 * be overridden by environment variables through relaxed binding.
 */
@Validated
@ConfigurationProperties(prefix = "roster")
public record RosterProperties(
    @NotNull ZoneId calendarZone,
    @Valid @NotNull Cors cors,
    @Valid @NotNull Security security,
    @Valid @NotNull Docs docs,
    @Valid @NotNull Duty duty,
    @Valid @NotNull Pairing pairing,
    @Valid @NotNull Idempotency idempotency,
    @Valid @NotNull Http http) {

  /** Report and release offsets of PRD 10 ({@code roster.duty.*}). */
  public record Duty(
      @NotNull Duration reportOffsetCockpit,
      @NotNull Duration reportOffsetCabin,
      @NotNull Duration releaseOffset) {

    public DutyOffsets offsets() {
      return new DutyOffsets(reportOffsetCockpit, reportOffsetCabin, releaseOffset);
    }
  }

  /**
   * PRD 7.4 leg gaps: inside one duty and between duties ({@code min-layover-gap}, ADR 0002 item
   * 2).
   */
  public record Pairing(@NotNull Duration minTurnaround, @NotNull Duration minLayoverGap) {

    public PairingLegRules.Limits limits() {
      return new PairingLegRules.Limits(minTurnaround, minLayoverGap);
    }
  }

  /** Lifetime of a stored Idempotency-Key response (PRD 7.7: 24 hours). */
  public record Idempotency(@NotNull Duration ttl) {}

  /** Largest accepted request body (PRD 21.2: 1 MB). */
  public record Http(@NotNull DataSize maxRequestBody) {}

  /** CORS origins; empty means no cross-origin access. */
  public record Cors(List<String> allowedOrigins) {
    public Cors {
      allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
    }
  }

  public record Security(
      @Valid @NotNull Jwt jwt,
      @Valid @NotNull Login login,
      @Valid @NotNull RateLimit rateLimit,
      @Min(4) int bcryptStrength,
      boolean trustForwardedHeaders) {}

  /**
   * @param secret HS256 key, at least 32 bytes (checked at startup)
   */
  public record Jwt(
      @NotBlank String secret,
      @NotNull Duration accessTokenTtl,
      @NotNull Duration refreshTokenTtl) {}

  /** Lockout after repeated failed logins (PRD 14). */
  public record Login(@Min(1) int maxFailedAttempts, @NotNull Duration lockoutDuration) {}

  /** Per-IP token buckets (PRD 21.2). */
  public record RateLimit(
      boolean enabled, @Min(1) int loginPerMinute, @Min(1) int otherPerMinute) {}

  /** Swagger UI and /v3/api-docs (PRD 21.2). */
  public record Docs(boolean enabled) {}
}
