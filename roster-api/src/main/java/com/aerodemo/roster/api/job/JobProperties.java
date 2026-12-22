package com.aerodemo.roster.api.job;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Scheduled jobs of PRD 18.3 ({@code roster.jobs.*}). Cron expressions run in the calendar zone.
 *
 * @param enabled false in tests, which call the jobs directly
 * @param refreshTokenRetention how long expired or revoked refresh tokens are kept (PRD 18.3: 30
 *     days)
 */
@Validated
@ConfigurationProperties(prefix = "roster.jobs")
public record JobProperties(
    boolean enabled,
    @NotBlank String swapExpiryCron,
    @NotBlank String idempotencyCleanupCron,
    @NotBlank String refreshTokenCleanupCron,
    @NotNull Duration refreshTokenRetention) {}
