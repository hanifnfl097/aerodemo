package com.aerodemo.roster.api.job;

import com.aerodemo.roster.api.swap.SwapService;
import com.aerodemo.roster.persistence.idempotency.IdempotencyStore;
import com.aerodemo.roster.persistence.user.RefreshTokenRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The API's jobs of PRD 18.3. Each public method is one run: the schedule calls it, and tests call
 * it directly. {@code credential-reminders} follows in M6; {@code stale-solver-recovery} runs in
 * the solver worker.
 */
@Component
public class ScheduledJobs {

  public static final String SWAP_EXPIRY = "swap-expiry";
  public static final String IDEMPOTENCY_CLEANUP = "idempotency-cleanup";
  public static final String REFRESH_TOKEN_CLEANUP = "refresh-token-cleanup";

  private final ScheduledJobRunner runner;
  private final SwapService swaps;
  private final IdempotencyStore idempotencyKeys;
  private final RefreshTokenRepository refreshTokens;
  private final JobProperties properties;
  private final Clock clock;

  ScheduledJobs(
      ScheduledJobRunner runner,
      SwapService swaps,
      IdempotencyStore idempotencyKeys,
      RefreshTokenRepository refreshTokens,
      JobProperties properties,
      Clock clock) {
    this.runner = runner;
    this.swaps = swaps;
    this.idempotencyKeys = idempotencyKeys;
    this.refreshTokens = refreshTokens;
    this.properties = properties;
    this.clock = clock;
  }

  /** Every 10 minutes: open swap requests past their deadline become EXPIRED. */
  @Scheduled(cron = "${roster.jobs.swap-expiry-cron}", zone = "${roster.calendar-zone}")
  public Optional<Integer> expireSwaps() {
    return runner.run(SWAP_EXPIRY, swaps::expireDue);
  }

  /** Daily 03:00: stored Idempotency-Key responses past their lifetime. */
  @Scheduled(cron = "${roster.jobs.idempotency-cleanup-cron}", zone = "${roster.calendar-zone}")
  public Optional<Integer> cleanIdempotencyKeys() {
    return runner.run(IDEMPOTENCY_CLEANUP, () -> idempotencyKeys.deleteExpired(clock.instant()));
  }

  /** Daily 03:10: refresh tokens expired or revoked more than the retention ago. */
  @Scheduled(cron = "${roster.jobs.refresh-token-cleanup-cron}", zone = "${roster.calendar-zone}")
  public Optional<Integer> cleanRefreshTokens() {
    Instant before = clock.instant().minus(properties.refreshTokenRetention());
    return runner.run(
        REFRESH_TOKEN_CLEANUP,
        () -> {
          refreshTokens.unlinkReplacementsOfStale(before);
          return refreshTokens.deleteStale(before);
        });
  }
}
