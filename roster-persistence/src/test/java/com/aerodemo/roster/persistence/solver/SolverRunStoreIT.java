package com.aerodemo.roster.persistence.solver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aerodemo.roster.persistence.demo.DemoDataSeeder;
import com.aerodemo.roster.persistence.solver.SolverRunStore.NewSuggestion;
import com.aerodemo.roster.persistence.solver.SolverRunStore.Run;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import com.aerodemo.roster.testsupport.persistence.PersistenceIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD 17.1 and 17.6 items 8 and 9: the solver queue in the database. */
@PersistenceIntegrationTest
class SolverRunStoreIT {

  private static final Instant T0 = Instant.parse("2026-12-28T02:00:00Z");

  @Autowired SolverRunStore store;
  @Autowired DemoDataSeeder seeder;
  @Autowired JdbcTemplate jdbc;
  @Autowired DatabaseCleaner cleaner;
  @Autowired PlatformTransactionManager transactions;

  private UUID scheduler;
  private UUID january;
  private UUID february;

  @BeforeEach
  void seed() {
    cleaner.truncateAll();
    seeder.seed();
    scheduler =
        jdbc.queryForObject("select id from users where username = 'scheduler1'", UUID.class);
    january =
        jdbc.queryForObject("select id from roster_periods where name = '2027-01'", UUID.class);
    february =
        jdbc.queryForObject(
            "insert into roster_periods (name, start_date, end_date)"
                + " values ('2027-02', date '2027-02-01', date '2027-02-28') returning id",
            UUID.class);
  }

  @Test
  void onlyOneActiveRunPerPeriod() {
    store.insert(january, scheduler, "{}");

    assertThat(store.hasActiveRun(january)).isTrue();
    assertThat(store.hasActiveRun(february)).isFalse();
    assertThatThrownBy(() -> store.insert(january, scheduler, "{}"))
        .isInstanceOf(DuplicateKeyException.class);
  }

  @Test
  void claimTakesTheOldestQueuedRunAndMarksItRunning() {
    UUID first = store.insert(january, scheduler, "{\"timeLimitSeconds\": 60}");
    UUID second = store.insert(february, scheduler, "{}");

    Run claimed = store.claimNext("worker-a", T0).orElseThrow();

    assertThat(claimed.id()).isEqualTo(first);
    assertThat(claimed.status()).isEqualTo(SolverRunStatus.RUNNING);
    assertThat(claimed.workerId()).isEqualTo("worker-a");
    assertThat(claimed.startedAt()).isEqualTo(T0);
    assertThat(claimed.heartbeatAt()).isEqualTo(T0);
    assertThat(claimed.version()).isEqualTo(1);
    assertThat(claimed.params()).contains("timeLimitSeconds");
    assertThat(store.claimNext("worker-a", T0).orElseThrow().id()).isEqualTo(second);
    assertThat(store.claimNext("worker-a", T0)).isEmpty();
  }

  /** PRD 17.6 item 9: while one worker holds its pick, another skips it. */
  @Test
  void twoWorkersNeverTakeTheSameRun() throws Exception {
    UUID first = store.insert(january, scheduler, "{}");
    UUID second = store.insert(february, scheduler, "{}");
    CountDownLatch claimed = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    TransactionTemplate tx = new TransactionTemplate(transactions);

    CompletableFuture<Optional<Run>> slow =
        CompletableFuture.supplyAsync(
            () ->
                tx.execute(
                    status -> {
                      Optional<Run> run = store.claimNext("worker-a", T0);
                      claimed.countDown();
                      await(release);
                      return run;
                    }));
    assertThat(claimed.await(10, TimeUnit.SECONDS)).isTrue();
    Optional<Run> fast = store.claimNext("worker-b", T0);
    Optional<Run> none = store.claimNext("worker-c", T0);
    release.countDown();

    assertThat(slow.get(10, TimeUnit.SECONDS).orElseThrow().id()).isEqualTo(first);
    assertThat(fast.orElseThrow().id()).isEqualTo(second);
    assertThat(fast.orElseThrow().workerId()).isEqualTo("worker-b");
    assertThat(none).isEmpty();
  }

  @Test
  void finishStoresSuggestionsOnlyWhileRunning() {
    UUID run = store.insert(january, scheduler, "{}");
    store.claimNext("worker-a", T0);
    List<NewSuggestion> suggestions = suggestions(2);

    assertThat(
            store.finish(
                run, SolverRunStatus.SUCCEEDED, "{\"suggestions\": 2}", null, T0, suggestions))
        .isTrue();

    Run done = store.find(run).orElseThrow();
    assertThat(done.status()).isEqualTo(SolverRunStatus.SUCCEEDED);
    assertThat(done.finishedAt()).isEqualTo(T0);
    assertThat(done.stats()).contains("suggestions");
    assertThat(store.suggestions(run)).hasSize(2);
    assertThat(store.finish(run, SolverRunStatus.FAILED, null, "again", T0, List.of())).isFalse();
    assertThatThrownBy(() -> store.finish(run, SolverRunStatus.RUNNING, null, null, T0, List.of()))
        .hasRootCauseInstanceOf(IllegalArgumentException.class);
  }

  /** PRD 17.6 item 7 (database half): a cancelled run stays CANCELLED when the worker finishes. */
  @Test
  void cancellationWinsOverALateFinish() {
    UUID run = store.insert(january, scheduler, "{}");
    store.claimNext("worker-a", T0);

    assertThat(store.cancel(run, T0.plusSeconds(5))).isTrue();
    assertThat(store.heartbeat(run, T0.plusSeconds(10))).contains(SolverRunStatus.CANCELLED);
    assertThat(store.finish(run, SolverRunStatus.SUCCEEDED, "{}", null, T0, suggestions(1)))
        .isFalse();

    Run cancelled = store.find(run).orElseThrow();
    assertThat(cancelled.status()).isEqualTo(SolverRunStatus.CANCELLED);
    assertThat(cancelled.finishedAt()).isEqualTo(T0.plusSeconds(5));
    assertThat(store.suggestions(run)).isEmpty();
    assertThat(store.cancel(run, T0)).isFalse();
    assertThat(store.hasActiveRun(january)).isFalse();
  }

  /** PRD 17.6 item 8: a RUNNING run with an old heartbeat becomes FAILED with WORKER_LOST. */
  @Test
  void staleRunsAreRecoveredAsWorkerLost() {
    UUID stale = store.insert(january, scheduler, "{}");
    store.claimNext("worker-a", T0);
    UUID fresh = store.insert(february, scheduler, "{}");
    store.claimNext("worker-b", T0);
    Instant now = T0.plus(Duration.ofSeconds(90));
    store.heartbeat(fresh, now.minusSeconds(5));

    List<UUID> recovered = store.recoverStale(now.minus(Duration.ofSeconds(60)), now);

    assertThat(recovered).containsExactly(stale);
    Run failed = store.find(stale).orElseThrow();
    assertThat(failed.status()).isEqualTo(SolverRunStatus.FAILED);
    assertThat(failed.errorMessage()).isEqualTo("WORKER_LOST");
    assertThat(store.find(fresh).orElseThrow().status()).isEqualTo(SolverRunStatus.RUNNING);
  }

  @Test
  void runsOfAPeriodAreListedNewestFirst() {
    UUID older = store.insert(january, scheduler, "{}");
    store.claimNext("worker-a", T0);
    store.finish(older, SolverRunStatus.TIMEOUT, "{}", null, T0, List.of());
    UUID newer = store.insert(january, scheduler, "{}");

    assertThat(store.forPeriod(january)).extracting(Run::id).containsExactly(newer, older);
  }

  private List<NewSuggestion> suggestions(int count) {
    List<UUID> pairings =
        jdbc.queryForList(
            "select p.id from pairings p where not exists"
                + " (select 1 from assignments a where a.pairing_id = p.id)"
                + " order by p.span_start limit ?",
            UUID.class,
            count);
    List<UUID> captains =
        jdbc.queryForList(
            "select id from crew_members where position = 'CAPTAIN' order by employee_no limit ?",
            UUID.class,
            count);
    return java.util.stream.IntStream.range(0, count)
        .mapToObj(i -> new NewSuggestion(pairings.get(i), captains.get(i), Position.CAPTAIN, 1))
        .toList();
  }

  private static void await(CountDownLatch latch) {
    try {
      latch.await(10, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
