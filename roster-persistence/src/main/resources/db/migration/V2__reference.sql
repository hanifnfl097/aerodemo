-- Reference data (PRD 7.1).
-- airports and aircraft_types carry version/updated_at so PUT can require If-Match (ADR 0002 item 9).

CREATE TABLE airports (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  iata_code char(3) NOT NULL,
  icao_code char(4),
  name varchar(120) NOT NULL,
  city varchar(80) NOT NULL,
  timezone varchar(64) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT uq_airports_iata_code UNIQUE (iata_code),
  CONSTRAINT uq_airports_icao_code UNIQUE (icao_code)
);

CREATE TABLE aircraft_types (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  code varchar(10) NOT NULL,
  name varchar(80) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT uq_aircraft_types_code UNIQUE (code)
);

CREATE TABLE aircraft_type_complements (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  aircraft_type_id uuid NOT NULL REFERENCES aircraft_types (id) ON DELETE RESTRICT,
  position varchar(20) NOT NULL
    CHECK (position IN ('CAPTAIN', 'FIRST_OFFICER', 'PURSER', 'FLIGHT_ATTENDANT')),
  required_count smallint NOT NULL CHECK (required_count > 0),
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_aircraft_type_complements_position UNIQUE (aircraft_type_id, position)
);
