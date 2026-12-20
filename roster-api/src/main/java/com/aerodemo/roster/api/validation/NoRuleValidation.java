package com.aerodemo.roster.api.validation;

import com.aerodemo.roster.rules.Violation;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Placeholder of M2 (PRD 23, M2 prompt item 3): no hour, duty or rest rule yet, so every proposal
 * passes. Overlap is still caught by {@code ex_assignment_no_overlap}. Replaced by the RuleEngine
 * in M3.
 */
@Component
class NoRuleValidation implements RuleValidationPort {

  @Override
  public List<Violation> validate(
      List<ProposedAssignment> proposed,
      Collection<UUID> removedAssignmentIds,
      Collection<UUID> crewScope) {
    return List.of();
  }
}
