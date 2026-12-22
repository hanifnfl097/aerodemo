-- Deleting a pairing removes the solver suggestions for it (ADR 0002). PRD 13.5 allows deleting a
-- pairing that has no assignments; with ON DELETE RESTRICT any pairing a solver run had looked at
-- could never be deleted again. A suggestion for a pairing that no longer exists cannot be
-- accepted, and the audit log keeps the history of the run.
ALTER TABLE solver_suggestions
  DROP CONSTRAINT solver_suggestions_pairing_id_fkey,
  ADD CONSTRAINT solver_suggestions_pairing_id_fkey
    FOREIGN KEY (pairing_id) REFERENCES pairings (id) ON DELETE CASCADE;
