-- Solver queue and its suggestions (PRD 7.7). Created now, used from M5.

CREATE TABLE solver_runs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  roster_period_id uuid NOT NULL REFERENCES roster_periods (id) ON DELETE RESTRICT,
  requested_by uuid NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
  status varchar(12) NOT NULL DEFAULT 'QUEUED'
    CHECK (status IN ('QUEUED', 'RUNNING', 'SUCCEEDED', 'INFEASIBLE', 'TIMEOUT', 'FAILED',
                      'CANCELLED')),
  params jsonb NOT NULL DEFAULT '{}'::jsonb,
  worker_id varchar(60),
  started_at timestamptz,
  finished_at timestamptz,
  heartbeat_at timestamptz,
  stats jsonb,
  error_message varchar(500),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0
);

-- Queue pick-up: SELECT ... WHERE status = 'QUEUED' ORDER BY created_at FOR UPDATE SKIP LOCKED.
CREATE INDEX ix_solver_runs_status_created ON solver_runs (status, created_at);

CREATE TABLE solver_suggestions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  solver_run_id uuid NOT NULL REFERENCES solver_runs (id) ON DELETE RESTRICT,
  pairing_id uuid NOT NULL REFERENCES pairings (id) ON DELETE RESTRICT,
  crew_member_id uuid NOT NULL REFERENCES crew_members (id) ON DELETE RESTRICT,
  position varchar(20) NOT NULL
    CHECK (position IN ('CAPTAIN', 'FIRST_OFFICER', 'PURSER', 'FLIGHT_ATTENDANT')),
  slot_no smallint NOT NULL CHECK (slot_no >= 1),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_solver_suggestions_slot UNIQUE (solver_run_id, pairing_id, position, slot_no)
);
