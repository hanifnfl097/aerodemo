-- Assignments (PRD 7.5). The table is exactly the SQL of PRD 8: one crew member can never be on two
-- pairings whose spans overlap. ex_assignment_no_overlap is DEFERRABLE INITIALLY IMMEDIATE so a swap
-- of two overlapping assignments can run in one transaction with SET CONSTRAINTS ... DEFERRED.

CREATE TABLE assignments (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  pairing_id uuid NOT NULL REFERENCES pairings(id),
  crew_member_id uuid NOT NULL REFERENCES crew_members(id),
  position varchar(20) NOT NULL
    CHECK (position IN ('CAPTAIN','FIRST_OFFICER','PURSER','FLIGHT_ATTENDANT')),
  slot_no smallint NOT NULL DEFAULT 1 CHECK (slot_no >= 1),
  source varchar(10) NOT NULL CHECK (source IN ('MANUAL','SOLVER','SWAP')),
  solver_run_id uuid REFERENCES solver_runs(id),
  span_start timestamptz NOT NULL,
  span_end timestamptz NOT NULL,
  created_by uuid REFERENCES users(id),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ck_assignment_span CHECK (span_end > span_start),
  CONSTRAINT uq_assignment_slot UNIQUE (pairing_id, position, slot_no),
  CONSTRAINT uq_assignment_crew_pairing UNIQUE (pairing_id, crew_member_id),
  CONSTRAINT ex_assignment_no_overlap EXCLUDE USING gist (
    crew_member_id WITH =,
    tstzrange(span_start, span_end, '[)') WITH &&)
    DEFERRABLE INITIALLY IMMEDIATE
);

CREATE INDEX ix_assignments_crew_span_start ON assignments (crew_member_id, span_start);
