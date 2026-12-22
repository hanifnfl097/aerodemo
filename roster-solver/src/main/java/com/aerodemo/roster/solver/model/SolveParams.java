package com.aerodemo.roster.solver.model;

/**
 * Tuning of one run (PRD 13.10, 17.1, 17.4, 17.5).
 *
 * @param timeLimitSeconds CP-SAT {@code max_time_in_seconds}
 * @param fairness weight of the workload spread, 0 to 10; 0 turns it off
 * @param workers CP-SAT {@code num_search_workers}; tests use 1 for deterministic results
 * @param maxDutyDatesPer7Days R08 approximation of PRD 17.3
 * @param unfilledWeight cost of one empty slot in the objective
 */
public record SolveParams(
    int timeLimitSeconds,
    int fairness,
    int workers,
    int maxDutyDatesPer7Days,
    long unfilledWeight) {

  /** Fixed CP-SAT seed of PRD 17.5. */
  public static final int RANDOM_SEED = 42;

  public SolveParams {
    if (timeLimitSeconds < 1) {
      throw new IllegalArgumentException("timeLimitSeconds must be at least 1");
    }
    if (fairness < 0 || fairness > 10) {
      throw new IllegalArgumentException("fairness must be 0 to 10");
    }
    if (workers < 1) {
      throw new IllegalArgumentException("workers must be at least 1");
    }
    if (maxDutyDatesPer7Days < 0) {
      throw new IllegalArgumentException("maxDutyDatesPer7Days must not be negative");
    }
    if (unfilledWeight < 1) {
      throw new IllegalArgumentException("unfilledWeight must be positive");
    }
  }
}
