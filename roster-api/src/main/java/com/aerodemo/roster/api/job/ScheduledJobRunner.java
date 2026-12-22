package com.aerodemo.roster.api.job;

import com.aerodemo.roster.api.common.metrics.RosterMetrics;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PRD 18.3: each job run is one transaction that first takes {@code
 * pg_try_advisory_xact_lock(hashtext(name))}. An instance that does not get the lock skips the
 * round, so several API instances never run the same job twice at once. The lock ends with the
 * transaction.
 */
@Component
public class ScheduledJobRunner {

  private static final Logger log = LoggerFactory.getLogger(ScheduledJobRunner.class);

  private final TransactionTemplate transactions;
  private final JdbcTemplate jdbc;
  private final RosterMetrics metrics;

  ScheduledJobRunner(TransactionTemplate transactions, JdbcTemplate jdbc, RosterMetrics metrics) {
    this.transactions = transactions;
    this.jdbc = jdbc;
    this.metrics = metrics;
  }

  /**
   * Runs {@code job} under the job's lock.
   *
   * @return the job's result, or empty when another instance holds the lock
   */
  public <T> Optional<T> run(String name, Supplier<T> job) {
    Optional<T> result;
    try {
      result = locked(name, job);
    } catch (RuntimeException e) {
      metrics.jobExecuted(name, "failed");
      throw e;
    }
    metrics.jobExecuted(name, result.isPresent() ? "done" : "skipped");
    return result;
  }

  private <T> Optional<T> locked(String name, Supplier<T> job) {
    return transactions.execute(
        status -> {
          Boolean locked =
              jdbc.queryForObject(
                  "select pg_try_advisory_xact_lock(hashtext(?))", Boolean.class, name);
          if (!Boolean.TRUE.equals(locked)) {
            log.info("JOB_SKIPPED name={} reason=locked", name);
            return Optional.empty();
          }
          long started = System.nanoTime();
          T result = job.get();
          log.info(
              "JOB_DONE name={} result={} ms={}",
              name,
              result,
              (System.nanoTime() - started) / 1_000_000);
          return Optional.ofNullable(result);
        });
  }
}
