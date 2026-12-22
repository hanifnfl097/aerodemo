-- Database guards for M5 races (ADR 0002 items 49 and 50). V6 and V8 stay as merged.

-- At most one QUEUED or RUNNING solver run per period: two simultaneous requests cannot both pass
-- the service check (SOLVER_RUN_ACTIVE).
CREATE UNIQUE INDEX ux_solver_runs_active_period ON solver_runs (roster_period_id)
  WHERE status IN ('QUEUED', 'RUNNING');

-- An assignment is offered in at most one open swap request at a time.
CREATE UNIQUE INDEX ux_swap_requests_open_assignment ON swap_requests (requester_assignment_id)
  WHERE status IN ('PENDING_PEER', 'PENDING_SCHEDULER');
