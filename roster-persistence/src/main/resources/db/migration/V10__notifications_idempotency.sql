-- Notifications (used from M4/M5) and idempotency keys (PRD 7.7, 15.3).

CREATE TABLE notifications (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
  type varchar(24) NOT NULL
    CHECK (type IN ('CREDENTIAL_EXPIRING', 'ROSTER_PUBLISHED', 'ASSIGNMENT_CHANGED',
                    'SWAP_REQUESTED', 'SWAP_DECIDED', 'LEAVE_DECIDED')),
  title varchar(120) NOT NULL,
  body varchar(500) NOT NULL,
  payload jsonb,
  read_at timestamptz,
  dedup_key varchar(120),
  created_at timestamptz NOT NULL DEFAULT now()
);

-- Unique when filled: prevents duplicate reminders.
CREATE UNIQUE INDEX uq_notifications_dedup_key ON notifications (dedup_key)
  WHERE dedup_key IS NOT NULL;
CREATE INDEX ix_notifications_user_unread ON notifications (user_id, read_at, created_at DESC);

CREATE TABLE idempotency_keys (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  key varchar(80) NOT NULL,
  user_id uuid NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
  request_hash char(64) NOT NULL,
  response_status smallint,
  response_body jsonb,
  expires_at timestamptz NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uq_idempotency_keys_user_key UNIQUE (user_id, key)
);

CREATE INDEX ix_idempotency_keys_expires ON idempotency_keys (expires_at);
