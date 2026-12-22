package com.aerodemo.roster.api.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** PRD 18.3: the cleanup jobs and the advisory lock that keeps one instance per run. */
class ScheduledJobsIT extends AbstractApiIT {

  @Autowired ScheduledJobs jobs;
  @Autowired DataSource dataSource;

  private int count(String table) {
    return jdbc.queryForObject("select count(*) from " + table, Integer.class);
  }

  @Test
  void idempotencyKeysAreRemovedOnceExpired() throws Exception {
    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, post("/api/v1/roster-periods/" + periodId() + "/solver-runs")),
                    Map.of())
                .header("Idempotency-Key", UUID.randomUUID().toString()))
        .andExpect(status().isAccepted());
    assertThat(count("idempotency_keys")).isEqualTo(1);

    clock.advance(Duration.ofHours(23));
    assertThat(jobs.cleanIdempotencyKeys()).contains(0);

    clock.advance(Duration.ofHours(2));
    assertThat(jobs.cleanIdempotencyKeys()).contains(1);
    assertThat(count("idempotency_keys")).isZero();
  }

  /** Expired or revoked more than 30 days ago; a rotated chain is removed whole. */
  @Test
  void staleRefreshTokensAreRemovedWithTheirChain() throws Exception {
    String refresh = loginJson(SCHEDULER, DEMO_PASSWORD).read("$.refreshToken");
    mockMvc
        .perform(withJson(post("/api/v1/auth/refresh"), Map.of("refreshToken", refresh)))
        .andExpect(status().isOk());
    int tokens = count("refresh_tokens");
    assertThat(tokens).isGreaterThanOrEqualTo(2);

    // Revoked just now and valid for 7 days: kept.
    clock.advance(Duration.ofDays(30));
    assertThat(jobs.cleanRefreshTokens()).contains(0);

    clock.advance(Duration.ofDays(8));
    Instant before = clock.instant().minus(Duration.ofDays(30));
    assertThat(jobs.cleanRefreshTokens()).contains(tokens);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from refresh_tokens where expires_at < ? or revoked_at < ?",
                Integer.class,
                java.sql.Timestamp.from(before),
                java.sql.Timestamp.from(before)))
        .isZero();
  }

  /** A second instance holding the job's lock makes this one skip the round. */
  @Test
  void aJobRunsOnlyWhereItGetsTheLock() throws Exception {
    try (Connection other = dataSource.getConnection();
        Statement statement = other.createStatement()) {
      statement.execute("select pg_advisory_lock(hashtext('" + ScheduledJobs.SWAP_EXPIRY + "'))");

      assertThat(jobs.expireSwaps()).isEqualTo(Optional.empty());
      // Other jobs have their own lock.
      assertThat(jobs.cleanIdempotencyKeys()).contains(0);

      statement.execute("select pg_advisory_unlock(hashtext('" + ScheduledJobs.SWAP_EXPIRY + "'))");
    }
    assertThat(jobs.expireSwaps()).contains(0);
  }
}
