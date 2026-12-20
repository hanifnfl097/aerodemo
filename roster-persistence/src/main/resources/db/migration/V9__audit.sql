-- Append-only audit trail (PRD 7.7, 15.2). No version: rows are never changed.

CREATE TABLE audit_events (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  occurred_at timestamptz NOT NULL DEFAULT now(),
  actor_user_id uuid REFERENCES users (id) ON DELETE RESTRICT,
  actor_username varchar(60),
  action varchar(40) NOT NULL,
  entity_type varchar(40) NOT NULL,
  entity_id uuid NOT NULL,
  roster_period_id uuid,
  before jsonb,
  after jsonb,
  request_id varchar(40),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_audit_events_entity ON audit_events (entity_type, entity_id);
CREATE INDEX ix_audit_events_period_occurred ON audit_events (roster_period_id, occurred_at DESC);

-- PRD 8: audit rows can only be added.
CREATE FUNCTION audit_events_immutable() RETURNS trigger AS $$
BEGIN
  RAISE EXCEPTION 'audit_events is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_events_immutable
  BEFORE UPDATE OR DELETE ON audit_events
  FOR EACH ROW EXECUTE FUNCTION audit_events_immutable();
