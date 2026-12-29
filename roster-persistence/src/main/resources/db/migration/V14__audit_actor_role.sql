-- The actor's role at the time of the action (ADR 0002 item 89). Copied like actor_username, because
-- an admin can change a user's role later (PATCH /users/{id}) and the trail must show the role the
-- action was taken under. Empty for system actors and for rows written before this migration: the
-- table is append-only, so old rows are not backfilled.
ALTER TABLE audit_events
  ADD COLUMN actor_role varchar(10)
    CONSTRAINT ck_audit_events_actor_role CHECK (actor_role IN ('ADMIN', 'SCHEDULER', 'CREW'));
