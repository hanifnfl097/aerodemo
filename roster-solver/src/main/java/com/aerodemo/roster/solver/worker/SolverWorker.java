package com.aerodemo.roster.solver.worker;

import com.aerodemo.roster.persistence.audit.AuditEventStore;
import com.aerodemo.roster.persistence.audit.AuditEventStore.NewAuditEvent;
import com.aerodemo.roster.persistence.rules.RuleInputLoader;
import com.aerodemo.roster.persistence.rules.RuleSettings;
import com.aerodemo.roster.persistence.solver.SolverRunParams;
import com.aerodemo.roster.persistence.solver.SolverRunStatus;
import com.aerodemo.roster.persistence.solver.SolverRunStore;
import com.aerodemo.roster.persistence.solver.SolverRunStore.NewSuggestion;
import com.aerodemo.roster.persistence.solver.SolverRunStore.Run;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.solver.model.RosterSolver;
import com.aerodemo.roster.solver.model.SolveParams;
import com.aerodemo.roster.solver.model.SolveResult;
import com.aerodemo.roster.solver.model.SolverInput;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * The queue worker of PRD 17.1: polls for a QUEUED run, solves it with a heartbeat that also
 * notices cancellation, and stores the outcome with its suggestions in one transaction. Stale runs
 * of lost workers are failed every {@code recovery-interval}.
 */
@Component
public class SolverWorker {

  private static final Logger log = LoggerFactory.getLogger(SolverWorker.class);

  /** {@code audit_events.actor_username} of worker entries; the user id stays empty (PRD 7.7). */
  static final String SYSTEM_ACTOR = "system";

  private final SolverRunStore store;
  private final RuleInputLoader loader;
  private final RuleSettings settings;
  private final SolverProperties properties;
  private final AuditEventStore audit;
  private final TransactionTemplate transactions;
  private final JsonMapper json;
  private final Clock clock;
  private final MeterRegistry meters;
  private final String workerId;
  private final ScheduledExecutorService heartbeats =
      Executors.newSingleThreadScheduledExecutor(
          r -> {
            Thread thread = new Thread(r, "solver-heartbeat");
            thread.setDaemon(true);
            return thread;
          });

  public SolverWorker(
      SolverRunStore store,
      RuleInputLoader loader,
      RuleSettings settings,
      SolverProperties properties,
      AuditEventStore audit,
      TransactionTemplate transactions,
      JsonMapper json,
      Clock clock,
      MeterRegistry meters) {
    this.store = store;
    this.loader = loader;
    this.settings = settings;
    this.properties = properties;
    this.audit = audit;
    this.transactions = transactions;
    this.json = json;
    this.clock = clock;
    this.meters = meters;
    String id =
        properties.workerId() == null || properties.workerId().isBlank()
            ? ProcessHandle.current().pid() + "@" + hostName()
            : properties.workerId();
    // solver_runs.worker_id is varchar(60).
    this.workerId = id.length() <= 60 ? id : id.substring(0, 60);
  }

  /** PRD 17.1 step 1: one run per poll; the next poll follows {@code poll-interval} later. */
  @Scheduled(
      fixedDelayString = "${roster.solver.poll-interval}",
      initialDelayString = "${roster.solver.poll-interval}")
  public void poll() {
    pollOnce();
  }

  /** Takes and processes one run; false when the queue was empty. */
  public boolean pollOnce() {
    Optional<Run> claimed = store.claimNext(workerId, clock.instant());
    claimed.ifPresent(this::process);
    return claimed.isPresent();
  }

  /** PRD 17.1 step 5. */
  @Scheduled(
      fixedDelayString = "${roster.solver.recovery-interval}",
      initialDelayString = "${roster.solver.recovery-interval}")
  public void recover() {
    List<UUID> lost =
        store.recoverStale(clock.instant().minus(properties.staleAfter()), clock.instant());
    if (!lost.isEmpty()) {
      log.warn("Solver runs failed as WORKER_LOST: {}", lost);
    }
  }

  private void process(Run run) {
    log.info("Solver run {} started on {}", run.id(), workerId);
    long started = System.nanoTime();
    SolveResult result;
    try {
      SolverRunParams params = json.readValue(run.params(), SolverRunParams.class);
      RosterSolver solver = new RosterSolver(input(run, params), solveParams(params));
      ScheduledFuture<?> heartbeat =
          heartbeats.scheduleAtFixedRate(
              () -> beat(run.id(), solver),
              properties.heartbeatInterval().toMillis(),
              properties.heartbeatInterval().toMillis(),
              TimeUnit.MILLISECONDS);
      try {
        result = solver.solve();
      } finally {
        heartbeat.cancel(false);
      }
    } catch (RuntimeException e) {
      log.error("Solver run {} failed", run.id(), e);
      finish(
          run,
          SolverRunStatus.FAILED,
          null,
          e.getClass().getSimpleName() + ": " + e.getMessage(),
          List.of(),
          started);
      return;
    }
    if (result.outcome() == SolveResult.Outcome.STOPPED) {
      log.info("Solver run {} stopped after cancellation", run.id());
      recordRun(SolverRunStatus.CANCELLED, started);
      return;
    }
    List<NewSuggestion> suggestions =
        result.proposals().stream()
            .map(p -> new NewSuggestion(p.pairingId(), p.crewId(), p.position(), p.slotNo()))
            .toList();
    finish(
        run,
        SolverRunStatus.valueOf(result.outcome().name()),
        json.writeValueAsString(result.stats()),
        result.errorMessage(),
        suggestions,
        started);
  }

  /** PRD 21.1: {@code roster.solver.run.duration} and {@code roster.solver.runs} by status. */
  private void recordRun(SolverRunStatus status, long startedNanos) {
    Timer.builder("roster.solver.run.duration")
        .description("Wall time of one solver run in the worker")
        .tag("status", status.name())
        .register(meters)
        .record(System.nanoTime() - startedNanos, TimeUnit.NANOSECONDS);
    Counter.builder("roster.solver.runs")
        .description("Solver runs finished by this worker")
        .tag("status", status.name())
        .register(meters)
        .increment();
  }

  /** Refreshes the heartbeat and stops the search once the run is no longer RUNNING. */
  private void beat(UUID runId, RosterSolver solver) {
    try {
      Optional<SolverRunStatus> status = store.heartbeat(runId, clock.instant());
      if (status.isEmpty() || status.get() != SolverRunStatus.RUNNING) {
        solver.stop();
      }
    } catch (RuntimeException e) {
      log.warn("Heartbeat of solver run {} failed", runId, e);
    }
  }

  private void finish(
      Run run,
      SolverRunStatus status,
      String statsJson,
      String error,
      List<NewSuggestion> suggestions,
      long startedNanos) {
    // solver_runs.error_message is varchar(500).
    String errorMessage = error == null || error.length() <= 500 ? error : error.substring(0, 500);
    Boolean kept =
        transactions.execute(
            tx -> {
              boolean stored =
                  store.finish(
                      run.id(), status, statsJson, errorMessage, clock.instant(), suggestions);
              if (!stored) {
                log.info("Solver run {} was no longer RUNNING; result discarded", run.id());
                return false;
              }
              Map<String, Object> after = new LinkedHashMap<>();
              after.put("status", status.name());
              after.put("suggestions", suggestions.size());
              if (errorMessage != null) {
                after.put("errorMessage", errorMessage);
              }
              audit.insert(
                  new NewAuditEvent(
                      clock.instant(),
                      null,
                      SYSTEM_ACTOR,
                      // A system actor has no role (ADR 0002 butir 89).
                      null,
                      "SOLVER_RUN_COMPLETED",
                      "SOLVER_RUN",
                      run.id(),
                      run.rosterPeriodId(),
                      null,
                      json.writeValueAsString(after),
                      null));
              return true;
            });
    // A discarded result means the run was cancelled while it ran.
    recordRun(Boolean.TRUE.equals(kept) ? status : SolverRunStatus.CANCELLED, startedNanos);
    log.info(
        "Solver run {} finished as {} with {} suggestions", run.id(), status, suggestions.size());
  }

  private SolverInput input(Run run, SolverRunParams params) {
    UUID period = run.rosterPeriodId();
    RosterSnapshot snapshot = loader.load(period, List.of(), List.of(), settings.zone());
    Set<UUID> toFill = new HashSet<>(store.activePairingIds(period));
    Set<UUID> released =
        params.lockExisting() ? Set.of() : new HashSet<>(store.solverAssignmentIds(period));
    return new SolverInput(
        snapshot, toFill, released, settings.config(), settings.zone(), settings.engine());
  }

  private SolveParams solveParams(SolverRunParams params) {
    return new SolveParams(
        params.timeLimitSeconds(),
        params.weights() == null ? 0 : params.weights().fairness(),
        properties.effectiveWorkers(),
        properties.maxDutyDatesPer7Days(),
        properties.unfilledWeight());
  }

  public String workerId() {
    return workerId;
  }

  @PreDestroy
  void shutdown() {
    heartbeats.shutdownNow();
  }

  private static String hostName() {
    String host = System.getenv("HOSTNAME");
    if (host == null || host.isBlank()) {
      host = System.getenv("COMPUTERNAME");
    }
    return host == null || host.isBlank() ? "worker" : host;
  }
}
