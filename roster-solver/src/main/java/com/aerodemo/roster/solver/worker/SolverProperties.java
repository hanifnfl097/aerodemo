package com.aerodemo.roster.solver.worker;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Worker settings of PRD 17.1 ({@code roster.solver.*}).
 *
 * @param workers CP-SAT {@code num_search_workers}; 0 means {@code min(4, CPUs)}
 * @param recoveryInterval how often stale RUNNING runs are failed (PRD 17.1 step 5: every minute)
 * @param workerId name stored in {@code solver_runs.worker_id}; empty means host name and pid
 */
@Validated
@ConfigurationProperties(prefix = "roster.solver")
public record SolverProperties(
    @NotNull Duration pollInterval,
    @NotNull Duration heartbeatInterval,
    @NotNull Duration staleAfter,
    @NotNull Duration recoveryInterval,
    @Min(0) int workers,
    @Min(0) int maxDutyDatesPer7Days,
    @Min(1) long unfilledWeight,
    String workerId) {

  public int effectiveWorkers() {
    return workers > 0 ? workers : Math.min(4, Runtime.getRuntime().availableProcessors());
  }
}
