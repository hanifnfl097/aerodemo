package com.aerodemo.roster.api.job;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Scheduled jobs of PRD 18.3 ({@code roster.jobs.*}). Cron expressions run in the calendar zone.
 *
 * @param enabled false in tests, which call the jobs directly
 * @param refreshTokenRetention how long expired or revoked refresh tokens are kept (PRD 18.3: 30
 *     days)
 * @param credentialReminderThresholds days before a credential ends that trigger a reminder; 0
 *     means "already ended" (PRD 18.2: 30, 14, 7, 0)
 */
@Validated
@ConfigurationProperties(prefix = "roster.jobs")
public record JobProperties(
    boolean enabled,
    @NotBlank String swapExpiryCron,
    @NotBlank String idempotencyCleanupCron,
    @NotBlank String refreshTokenCleanupCron,
    @NotBlank String credentialRemindersCron,
    @NotNull Duration refreshTokenRetention,
    @NotEmpty List<@NotNull @PositiveOrZero Integer> credentialReminderThresholds) {}
