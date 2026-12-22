package com.aerodemo.roster.persistence.solver;

/**
 * Enum {@code solver_status} (PRD 7.7, 16, 17.5). A run is queued, picked up by a worker, and ends
 * in one of five final states; it never leaves a final state (a new run is requested instead).
 */
public enum SolverRunStatus {
  QUEUED,
  RUNNING,
  SUCCEEDED,
  INFEASIBLE,
  TIMEOUT,
  FAILED,
  CANCELLED;

  /** QUEUED or RUNNING: at most one per period (V11). */
  public boolean isActive() {
    return this == QUEUED || this == RUNNING;
  }

  /** True for the transitions of PRD 16 and 17.1. */
  public boolean canMoveTo(SolverRunStatus target) {
    return switch (this) {
      case QUEUED -> target == RUNNING || target == CANCELLED;
      case RUNNING ->
          target == SUCCEEDED
              || target == INFEASIBLE
              || target == TIMEOUT
              || target == FAILED
              || target == CANCELLED;
      case SUCCEEDED, INFEASIBLE, TIMEOUT, FAILED, CANCELLED -> false;
    };
  }
}
