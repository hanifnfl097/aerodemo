package com.aerodemo.roster.api.common.metrics;

import com.aerodemo.roster.rules.Violation;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Collection;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The API's Micrometer metrics of PRD 21.1, exposed at {@code /actuator/prometheus} (ADMIN only).
 * The solver's two metrics live in the worker.
 */
@Component
public class RosterMetrics {

  /** Tag {@code scope} of {@code roster.validation.duration}. */
  public enum ValidationScope {
    CREW,
    PERIOD,
    SWAP;

    String tag() {
      return name().toLowerCase(java.util.Locale.ROOT);
    }
  }

  /** Tag {@code type} of {@code roster.api.conflicts}. */
  public enum ConflictType {
    VERSION,
    OVERLAP,
    DUPLICATE;

    String tag() {
      return name().toLowerCase(java.util.Locale.ROOT);
    }
  }

  private final MeterRegistry registry;

  public RosterMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  /**
   * Times one rule engine run ({@code roster.validation.duration}) and counts the violations it
   * found ({@code roster.violations}, by code and severity).
   */
  public <T extends Collection<Violation>> T validation(ValidationScope scope, Supplier<T> run) {
    T violations =
        Timer.builder("roster.validation.duration")
            .description("Duration of one rule engine validation")
            .tag("scope", scope.tag())
            .register(registry)
            .record(run);
    if (violations != null) {
      violations.stream()
          .collect(
              Collectors.groupingBy(
                  v -> new CodeAndSeverity(String.valueOf(v.code()), v.severity().name()),
                  Collectors.counting()))
          .forEach(
              (key, count) ->
                  Counter.builder("roster.violations")
                      .description("Violations found by validations")
                      .tag("code", key.code())
                      .tag("severity", key.severity())
                      .register(registry)
                      .increment(count));
    }
    return violations;
  }

  /**
   * {@code roster.assignments.created} by source (MANUAL, SOLVER). Inside a transaction the count
   * is added once it commits, so a rolled-back request leaves the metric alone.
   */
  public void assignmentsCreated(String source, int count) {
    if (count <= 0) {
      return;
    }
    Runnable increment =
        () ->
            Counter.builder("roster.assignments.created")
                .description("Assignments created")
                .tag("source", source)
                .register(registry)
                .increment(count);
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              increment.run();
            }
          });
    } else {
      increment.run();
    }
  }

  /** {@code roster.api.conflicts}: a request refused for a version, overlap or duplicate. */
  public void conflict(ConflictType type) {
    Counter.builder("roster.api.conflicts")
        .description("Requests refused because of a conflict")
        .tag("type", type.tag())
        .register(registry)
        .increment();
  }

  /** {@code roster.jobs.executed}: one run of a scheduled job and how it ended. */
  public void jobExecuted(String job, String outcome) {
    Counter.builder("roster.jobs.executed")
        .description("Scheduled job runs")
        .tag("job", job)
        .tag("outcome", outcome)
        .register(registry)
        .increment();
  }

  private record CodeAndSeverity(String code, String severity) {}
}
