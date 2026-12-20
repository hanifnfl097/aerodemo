-- Users and sessions (PRD 7.2, 14).

CREATE TABLE users (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  username varchar(60) NOT NULL,
  password_hash varchar(100) NOT NULL,
  role varchar(10) NOT NULL CHECK (role IN ('ADMIN', 'SCHEDULER', 'CREW')),
  crew_member_id uuid REFERENCES crew_members (id) ON DELETE RESTRICT,
  enabled boolean NOT NULL DEFAULT true,
  failed_login_count int NOT NULL DEFAULT 0 CHECK (failed_login_count >= 0),
  locked_until timestamptz,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT uq_users_username UNIQUE (username),
  CONSTRAINT uq_users_crew_member UNIQUE (crew_member_id),
  CONSTRAINT ck_users_username_lowercase CHECK (username = lower(username)),
  -- CREW accounts must link to a crew member; other roles must not.
  CONSTRAINT ck_users_crew_link CHECK ((role = 'CREW') = (crew_member_id IS NOT NULL))
);

CREATE TABLE refresh_tokens (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
  token_hash char(64) NOT NULL,
  expires_at timestamptz NOT NULL,
  revoked_at timestamptz,
  replaced_by_id uuid REFERENCES refresh_tokens (id) ON DELETE RESTRICT,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash)
);

CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);
