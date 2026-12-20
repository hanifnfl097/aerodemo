package com.aerodemo.roster.api.validation;

import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.Violation;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Validates the roster as it would look after a change (PRD 9, 13.5 steps 4 and 5). M2 ships {@link
 * NoRuleValidation}; M3 puts the RuleEngine behind this port.
 */
public interface RuleValidationPort {

  /**
   * @param proposed assignments added or changed by the request; {@code assignmentId} is null for a
   *     new one
   * @param removedAssignmentIds assignments that disappear with the change
   * @param crewScope crew members whose rules are evaluated
   * @return every violation, ERROR and WARNING alike
   */
  List<Violation> validate(
      List<ProposedAssignment> proposed,
      Collection<UUID> removedAssignmentIds,
      Collection<UUID> crewScope);

  record ProposedAssignment(
      UUID assignmentId, UUID pairingId, UUID crewMemberId, Position position, int slotNo) {}
}
