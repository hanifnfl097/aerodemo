-- Swap requests keep their requester (ADR 0002). Without it a one-way swap, once approved, no longer
-- says who asked: the requester assignment then belongs to the target. Existing rows take the crew
-- member who holds the requester assignment now, which is the requester for every open request.
ALTER TABLE swap_requests
  ADD COLUMN requester_crew_member_id uuid REFERENCES crew_members (id) ON DELETE RESTRICT;

UPDATE swap_requests s
   SET requester_crew_member_id = a.crew_member_id
  FROM assignments a
 WHERE a.id = s.requester_assignment_id;

ALTER TABLE swap_requests ALTER COLUMN requester_crew_member_id SET NOT NULL;

CREATE INDEX ix_swap_requests_requester_status
  ON swap_requests (requester_crew_member_id, status);

-- Deleting an assignment removes the swap requests that name it (ADR 0002). With ON DELETE
-- RESTRICT an assignment that was ever part of a swap could never be deleted, nor its pairing.
-- The API refuses the delete while such a request is still open; the audit log keeps the history.
ALTER TABLE swap_requests
  DROP CONSTRAINT swap_requests_requester_assignment_id_fkey,
  ADD CONSTRAINT swap_requests_requester_assignment_id_fkey
    FOREIGN KEY (requester_assignment_id) REFERENCES assignments (id) ON DELETE CASCADE,
  DROP CONSTRAINT swap_requests_counter_assignment_id_fkey,
  ADD CONSTRAINT swap_requests_counter_assignment_id_fkey
    FOREIGN KEY (counter_assignment_id) REFERENCES assignments (id) ON DELETE CASCADE;
