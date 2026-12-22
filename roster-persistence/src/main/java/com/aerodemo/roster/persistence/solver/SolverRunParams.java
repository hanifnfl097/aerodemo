package com.aerodemo.roster.persistence.solver;

/**
 * Content of {@code solver_runs.params} (PRD 7.7, 13.10): written by the API, read by the worker.
 *
 * @param timeLimitSeconds 1 to 300
 * @param lockExisting false releases the period's SOLVER assignments (PRD 17.2)
 */
public record SolverRunParams(int timeLimitSeconds, boolean lockExisting, Weights weights) {

  /** Objective weights; {@code fairness} 0 to 10. */
  public record Weights(int fairness) {}
}
