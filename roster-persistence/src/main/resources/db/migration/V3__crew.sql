-- Crew and eligibility (PRD 7.3).
-- crew_absences lives here instead of V8 (ADR 0002 item 1); its leave_request_id foreign key is
-- added in M2 once leave_requests exists. Qualifications, credentials and absences carry
-- version/updated_at so PUT and DELETE can require If-Match (ADR 0002 item 9).

CREATE TABLE crew_members (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  employee_no varchar(12) NOT NULL,
  full_name varchar(120) NOT NULL,
  role_group varchar(10) NOT NULL CHECK (role_group IN ('COCKPIT', 'CABIN')),
  position varchar(20) NOT NULL
    CHECK (position IN ('CAPTAIN', 'FIRST_OFFICER', 'PURSER', 'FLIGHT_ATTENDANT')),
  base_airport_id uuid NOT NULL REFERENCES airports (id) ON DELETE RESTRICT,
  status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
  hired_on date NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT uq_crew_members_employee_no UNIQUE (employee_no),
  CONSTRAINT ck_crew_members_position_group CHECK (
    (role_group = 'COCKPIT' AND position IN ('CAPTAIN', 'FIRST_OFFICER'))
    OR (role_group = 'CABIN' AND position IN ('PURSER', 'FLIGHT_ATTENDANT')))
);

CREATE INDEX ix_crew_members_status_group_position
  ON crew_members (status, role_group, position);

CREATE TABLE crew_qualifications (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  crew_member_id uuid NOT NULL REFERENCES crew_members (id) ON DELETE RESTRICT,
  aircraft_type_id uuid NOT NULL REFERENCES aircraft_types (id) ON DELETE RESTRICT,
  valid_from date NOT NULL,
  valid_until date,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT uq_crew_qualifications_start UNIQUE (crew_member_id, aircraft_type_id, valid_from),
  CONSTRAINT ck_crew_qualifications_range CHECK (valid_until IS NULL OR valid_until > valid_from)
);

CREATE INDEX ix_crew_qualifications_type_crew
  ON crew_qualifications (aircraft_type_id, crew_member_id);

CREATE TABLE crew_credentials (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  crew_member_id uuid NOT NULL REFERENCES crew_members (id) ON DELETE RESTRICT,
  type varchar(24) NOT NULL
    CHECK (type IN ('LICENSE', 'MEDICAL', 'RECURRENT_TRAINING', 'SEP_TRAINING')),
  valid_from date NOT NULL,
  valid_until date NOT NULL,
  reference_no varchar(40),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ck_crew_credentials_range CHECK (valid_until > valid_from)
);

CREATE INDEX ix_crew_credentials_crew_type_until
  ON crew_credentials (crew_member_id, type, valid_until);

CREATE TABLE crew_hour_baselines (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  crew_member_id uuid NOT NULL REFERENCES crew_members (id) ON DELETE RESTRICT,
  calendar_year smallint NOT NULL,
  flight_minutes int NOT NULL CHECK (flight_minutes >= 0),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_crew_hour_baselines_year UNIQUE (crew_member_id, calendar_year)
);

CREATE TABLE crew_absences (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  crew_member_id uuid NOT NULL REFERENCES crew_members (id) ON DELETE RESTRICT,
  type varchar(16) NOT NULL CHECK (type IN ('ANNUAL_LEAVE', 'SICK', 'TRAINING', 'OTHER')),
  start_date date NOT NULL,
  end_date date NOT NULL,
  leave_request_id uuid,
  note varchar(200),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ck_crew_absences_range CHECK (end_date >= start_date)
);

-- PRD 8: absences of one crew member must not overlap.
ALTER TABLE crew_absences ADD CONSTRAINT ex_absence_no_overlap
  EXCLUDE USING gist (crew_member_id WITH =, daterange(start_date, end_date, '[]') WITH &&);
