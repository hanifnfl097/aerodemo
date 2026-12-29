package com.aerodemo.roster.solver.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.persistence.demo.DemoDataSeeder;
import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.persistence.solver.SolverRunStatus;
import com.aerodemo.roster.persistence.solver.SolverRunStore;
import com.aerodemo.roster.persistence.solver.SolverRunStore.Run;
import com.aerodemo.roster.persistence.solver.SolverRunStore.Suggestion;
import com.aerodemo.roster.rules.Assignment;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import com.aerodemo.roster.solver.testsupport.SolverIntegrationTest;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * PRD 17.1 and 17.6 items 7 and 8, plus the seed run of PRD 19: the worker driven directly against
 * real PostgreSQL with the demo data. Two workers claiming at once is covered by {@code
 * SolverRunStoreIT}.
 */
@SolverIntegrationTest
class SolverWorkerIT {

  @Autowired SolverWorker worker;
  @Autowired SolverRunStore store;
  @Autowired DemoDataSeeder seeder;
  @Autowired RuleInputLoader loader;
  @Autowired RuleSettings settings;
  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;
  @Autowired DatabaseCleaner cleaner;

  UUID period;
  UUID scheduler;

  @BeforeEach
  void seed() {
    cleaner.truncateAll();
    seeder.seed(settings);
    period =
        jdbc.queryForObject(
            "select id from roster_periods where start_date = date '2027-01-01'", UUID.class);
    scheduler =
        jdbc.queryForObject(
            "select id from users where role = 'SCHEDULER' order by username limit 1", UUID.class);
  }

  @Test
  void seedRunSucceedsWithoutErrorsAndReportsT7AsUnfillable() {
    UUID runId = store.insert(period, scheduler, params(20, true, 5));

    assertThat(worker.pollOnce()).isTrue();

    Run run = store.find(runId).orElseThrow();
    assertThat(run.status()).isEqualTo(SolverRunStatus.SUCCEEDED);
    assertThat(run.workerId()).isEqualTo(worker.workerId());
    JsonNode stats = json.readTree(run.stats());
    assertThat(stats.get("suggestions").asInt()).isPositive();
    // Scenario T7 of PRD 19 is the seed pairing P2701-T7-1.
    assertThat(stats.get("unfillablePairings").findValuesAsString("code"))
        .as("stats %s", run.stats())
        .containsExactly("P2701-T7-1");
    // That every other seat can be filled is SeedSolverIT's job, with a realistic run.

    List<Suggestion> suggestions = store.suggestions(runId);
    assertThat(suggestions).hasSize(stats.get("suggestions").asInt());
    List<Assignment> added =
        suggestions.stream()
            .map(
                s ->
                    new Assignment(
                        s.id(), s.pairingId(), s.crewMemberId(), s.position(), s.slotNo()))
            .toList();
    RosterSnapshot after =
        loader.load(period, List.of(), List.of(), settings.zone()).with(added, List.of());
    List<Violation> errors =
        settings
            .engine()
            .validate(after, settings.config(), settings.zone(), Set.of())
            .violations()
            .stream()
            .filter(v -> v.severity() == Severity.ERROR)
            .filter(v -> v.assignmentIds().stream().anyMatch(id -> isSuggestion(id, added)))
            .toList();
    assertThat(errors).isEmpty();

    assertThat(
            jdbc.queryForObject(
                "select actor_username from audit_events"
                    + " where action = 'SOLVER_RUN_COMPLETED' and entity_id = ?",
                String.class,
                runId))
        .isEqualTo(SolverWorker.SYSTEM_ACTOR);
    // A system actor has no role (ADR 0002 butir 89).
    assertThat(
            jdbc.queryForObject(
                "select count(*) from audit_events"
                    + " where action = 'SOLVER_RUN_COMPLETED' and entity_id = ?"
                    + " and actor_role is null",
                Integer.class,
                runId))
        .isEqualTo(1);
  }

  @Test
  void emptyQueueDoesNothing() {
    assertThat(worker.pollOnce()).isFalse();
  }

  /** PRD 17.6 item 7: cancelling a RUNNING run stops the search within 15 seconds. */
  @Test
  void cancellingARunningRunStopsTheWorkerQuickly() throws Exception {
    UUID runId = store.insert(period, scheduler, params(300, false, 10));
    CompletableFuture<Boolean> polled = CompletableFuture.supplyAsync(worker::pollOnce);
    awaitStatus(runId, SolverRunStatus.RUNNING, Duration.ofSeconds(60));
    // Give the search time to start before cancelling.
    TimeUnit.SECONDS.sleep(2);

    long cancelledAt = System.nanoTime();
    assertThat(store.cancel(runId, Instant.now())).isTrue();

    assertThat(polled.get(15, TimeUnit.SECONDS)).isTrue();
    assertThat(Duration.ofNanos(System.nanoTime() - cancelledAt))
        .isLessThan(Duration.ofSeconds(15));
    Run run = store.find(runId).orElseThrow();
    assertThat(run.status()).isEqualTo(SolverRunStatus.CANCELLED);
    assertThat(store.suggestions(runId)).isEmpty();
  }

  /** PRD 17.6 item 8. */
  @Test
  void runsOfALostWorkerFailAsWorkerLost() {
    UUID runId = store.insert(period, scheduler, params(60, true, 5));
    store.claimNext("lost-worker", Instant.now().minus(Duration.ofMinutes(5)));

    worker.recover();

    Run run = store.find(runId).orElseThrow();
    assertThat(run.status()).isEqualTo(SolverRunStatus.FAILED);
    assertThat(run.errorMessage()).isEqualTo("WORKER_LOST");
  }

  @Test
  void unreadableParamsFailTheRun() {
    UUID runId = store.insert(period, scheduler, "{\"timeLimitSeconds\":\"soon\"}");

    worker.pollOnce();

    Run run = store.find(runId).orElseThrow();
    assertThat(run.status()).isEqualTo(SolverRunStatus.FAILED);
    assertThat(run.errorMessage()).isNotBlank();
  }

  private static boolean isSuggestion(UUID id, List<Assignment> added) {
    return added.stream().anyMatch(a -> a.id().equals(id));
  }

  private void awaitStatus(UUID runId, SolverRunStatus status, Duration timeout)
      throws InterruptedException {
    long deadline = System.nanoTime() + timeout.toNanos();
    while (store.find(runId).orElseThrow().status() != status) {
      assertThat(System.nanoTime()).as("waiting for %s", status).isLessThan(deadline);
      TimeUnit.MILLISECONDS.sleep(100);
    }
  }

  private static String params(int timeLimit, boolean lockExisting, int fairness) {
    return "{\"timeLimitSeconds\":"
        + timeLimit
        + ",\"lockExisting\":"
        + lockExisting
        + ",\"weights\":{\"fairness\":"
        + fairness
        + "}}";
  }
}
