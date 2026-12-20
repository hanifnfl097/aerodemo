-- Leave and swap requests (PRD 7.6). Created now, used from M5. crew_absences already exists in V3
-- (ADR 0002 item 1); its link to leave_requests gets the foreign key here.

CREATE TABLE leave_requests (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  crew_member_id uuid NOT NULL REFERENCES crew_members (id) ON DELETE RESTRICT,
  type varchar(16) NOT NULL CHECK (type IN ('ANNUAL_LEAVE', 'TRAINING', 'OTHER')),
  start_date date NOT NULL,
  end_date date NOT NULL,
  reason varchar(300),
  status varchar(10) NOT NULL DEFAULT 'PENDING'
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
  decided_by uuid REFERENCES users (id) ON DELETE RESTRICT,
  decided_at timestamptz,
  decision_note varchar(300),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ck_leave_requests_range CHECK (end_date >= start_date)
);

CREATE INDEX ix_leave_requests_crew_status ON leave_requests (crew_member_id, status);

CREATE TABLE swap_requests (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  requester_assignment_id uuid NOT NULL REFERENCES assignments (id) ON DELETE RESTRICT,
  target_crew_member_id uuid NOT NULL REFERENCES crew_members (id) ON DELETE RESTRICT,
  counter_assignment_id uuid REFERENCES assignments (id) ON DELETE RESTRICT,
  status varchar(20) NOT NULL DEFAULT 'PENDING_PEER'
    CHECK (status IN ('PENDING_PEER', 'PENDING_SCHEDULER', 'APPROVED', 'REJECTED', 'CANCELLED',
                      'EXPIRED')),
  reason varchar(300),
  validation_snapshot jsonb,
  expires_at timestamptz NOT NULL,
  decided_by uuid REFERENCES users (id) ON DELETE RESTRICT,
  decided_at timestamptz,
  decision_note varchar(300),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0
);

CREATE INDEX ix_swap_requests_status_expires ON swap_requests (status, expires_at);
CREATE INDEX ix_swap_requests_target_status ON swap_requests (target_crew_member_id, status);

ALTER TABLE crew_absences ADD CONSTRAINT fk_crew_absences_leave_request
  FOREIGN KEY (leave_request_id) REFERENCES leave_requests (id) ON DELETE RESTRICT;
