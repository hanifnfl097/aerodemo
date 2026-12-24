package com.aerodemo.roster.api.validation;

import com.aerodemo.roster.rules.FlightTimeLimits;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.Violation;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Validates the roster as it would look after a change (PRD 9, 13.5 steps 4 and 5). */
public interface RuleValidationPort {

  /**
   * @param periodId period whose load window applies
   * @param proposed assignments added or changed by the request; {@code assignmentId} is null for a
   *     new one
   * @param removedAssignmentIds assignments that disappear with the change
   * @param crewScope crew members whose rules are evaluated
   * @return every violation, ERROR and WARNING alike, in engine order
   */
  List<Violation> validate(
      UUID periodId,
      List<ProposedAssignment> proposed,
      Collection<UUID> removedAssignmentIds,
      Collection<UUID> crewScope);

  /**
   * Same as {@link #validate} for the state after a swap (PRD 13.9); kept apart so the swap check
   * has its own {@code roster.validation.duration} scope (PRD 21.1).
   */
  List<Violation> validateSwap(
      UUID periodId, List<ProposedAssignment> proposed, Collection<UUID> crewScope);

  /** Every violation of the period with an empty crew scope (PRD 13.3 violations). */
  List<Violation> validatePeriod(UUID periodId);

  /**
   * Dry runs of each crew member taking one slot, on one snapshot (PRD 13.4 candidates).
   *
   * @param replacedAssignmentId the slot's current assignment, which each crew member replaces as
   *     in an update of that assignment; null for an empty slot
   * @return one check per crew member, in the given order
   */
  List<CandidateCheck> candidates(
      UUID periodId,
      UUID pairingId,
      Position position,
      int slotNo,
      UUID replacedAssignmentId,
      List<UUID> crewIds);

  record ProposedAssignment(
      UUID assignmentId, UUID pairingId, UUID crewMemberId, Position position, int slotNo) {}

  /**
   * @param usages flight time used against each limit at the end of the pairing, with the pairing
   *     added; empty for crew without flight time limits
   */
  record CandidateCheck(
      UUID crewMemberId, List<Violation> violations, List<FlightTimeLimits.Usage> usages) {}
}
