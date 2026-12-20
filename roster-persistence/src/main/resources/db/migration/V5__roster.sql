-- Roster periods, flights and pairings (PRD 7.4, 8).
-- Time spans are two timestamptz columns; exclusion constraints use range expressions so Hibernate
-- never maps a range type.

CREATE TABLE roster_periods (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  name varchar(60) NOT NULL,
  start_date date NOT NULL,
  end_date date NOT NULL,
  status varchar(10) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
  published_at timestamptz,
  published_by uuid REFERENCES users (id) ON DELETE RESTRICT,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT uq_roster_periods_name UNIQUE (name),
  CONSTRAINT ck_roster_periods_range CHECK (end_date >= start_date)
);

-- PRD 8: roster periods must not overlap.
ALTER TABLE roster_periods ADD CONSTRAINT ex_period_no_overlap
  EXCLUDE USING gist (daterange(start_date, end_date, '[]') WITH &&);

CREATE TABLE flights (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  roster_period_id uuid NOT NULL REFERENCES roster_periods (id) ON DELETE RESTRICT,
  flight_no varchar(8) NOT NULL,
  origin_id uuid NOT NULL REFERENCES airports (id) ON DELETE RESTRICT,
  destination_id uuid NOT NULL REFERENCES airports (id) ON DELETE RESTRICT,
  sched_departure timestamptz NOT NULL,
  sched_arrival timestamptz NOT NULL,
  aircraft_type_id uuid NOT NULL REFERENCES aircraft_types (id) ON DELETE RESTRICT,
  status varchar(10) NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'CANCELLED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT uq_flights_no_departure UNIQUE (flight_no, sched_departure),
  CONSTRAINT ck_flights_route CHECK (destination_id <> origin_id),
  CONSTRAINT ck_flights_times CHECK (sched_arrival > sched_departure)
);

CREATE INDEX ix_flights_period_departure ON flights (roster_period_id, sched_departure);

CREATE TABLE pairings (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  roster_period_id uuid NOT NULL REFERENCES roster_periods (id) ON DELETE RESTRICT,
  code varchar(16) NOT NULL,
  base_airport_id uuid NOT NULL REFERENCES airports (id) ON DELETE RESTRICT,
  aircraft_type_id uuid NOT NULL REFERENCES aircraft_types (id) ON DELETE RESTRICT,
  span_start timestamptz NOT NULL,
  span_end timestamptz NOT NULL,
  status varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'CANCELLED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT uq_pairings_period_code UNIQUE (roster_period_id, code),
  CONSTRAINT ck_pairings_span CHECK (span_end > span_start)
);

CREATE INDEX ix_pairings_period_span_start ON pairings (roster_period_id, span_start);

CREATE TABLE pairing_legs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  pairing_id uuid NOT NULL REFERENCES pairings (id) ON DELETE RESTRICT,
  flight_id uuid NOT NULL REFERENCES flights (id) ON DELETE RESTRICT,
  duty_no smallint NOT NULL CHECK (duty_no >= 1),
  leg_no smallint NOT NULL CHECK (leg_no >= 1),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_pairing_legs_flight UNIQUE (flight_id),
  CONSTRAINT uq_pairing_legs_leg_no UNIQUE (pairing_id, leg_no)
);
