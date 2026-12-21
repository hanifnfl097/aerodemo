package com.aerodemo.roster.api.pairing;

import com.aerodemo.roster.persistence.assignment.Assignment;
import com.aerodemo.roster.persistence.assignment.AssignmentRepository;
import com.aerodemo.roster.persistence.crew.CrewMember;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.roster.RosterPairing;
import com.aerodemo.roster.persistence.roster.RosterPairingRepository;
import com.aerodemo.roster.rules.MessageCatalog;
import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns a rejection by {@code ex_assignment_no_overlap} into an ASSIGNMENT_OVERLAP violation that
 * names both pairings (PRD 13.5 step 7). The failed transaction cannot run queries any more, so the
 * facts are read in a fresh read-only transaction, which also sees the competing assignment that
 * won the race.
 */
@Component
public class OverlapExplainer {

  public static final String CONSTRAINT = "ex_assignment_no_overlap";

  private final AssignmentRepository assignments;
  private final CrewMemberRepository crewMembers;
  private final RosterPairingRepository pairings;
  private final MessageCatalog messages;
  private final TransactionTemplate readOnlyNew;

  OverlapExplainer(
      AssignmentRepository assignments,
      CrewMemberRepository crewMembers,
      RosterPairingRepository pairings,
      MessageCatalog messages,
      PlatformTransactionManager transactionManager) {
    this.assignments = assignments;
    this.crewMembers = crewMembers;
    this.pairings = pairings;
    this.messages = messages;
    this.readOnlyNew = new TransactionTemplate(transactionManager);
    readOnlyNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    readOnlyNew.setReadOnly(true);
  }

  /**
   * The crew member among {@code candidates} named in the database error; the error detail lists
   * the conflicting key, which starts with the crew member id.
   */
  public static Optional<UUID> crewIn(
      DataIntegrityViolationException error, Collection<UUID> candidates) {
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      String message = cause.getMessage();
      if (message == null) {
        continue;
      }
      for (UUID candidate : candidates) {
        if (message.contains(candidate.toString())) {
          return Optional.of(candidate);
        }
      }
    }
    return candidates.size() == 1 ? candidates.stream().findFirst() : Optional.empty();
  }

  /** Overlap of {@code crewMemberId} taking {@code pairingId} over {@code [start, end)}. */
  public Violation explain(UUID crewMemberId, UUID pairingId, Instant start, Instant end) {
    return readOnlyNew.execute(
        status -> {
          CrewMember crew = crewMembers.findById(crewMemberId).orElseThrow();
          RosterPairing pairing = pairings.findById(pairingId).orElseThrow();
          Optional<RosterPairing> other =
              assignments.findOverlapping(crewMemberId, start, end).stream()
                  .map(Assignment::getPairingId)
                  .filter(id -> !id.equals(pairingId))
                  .findFirst()
                  .flatMap(pairings::findById);
          return overlap(crew, pairing, other.orElse(null));
        });
  }

  /**
   * ASSIGNMENT_OVERLAP of rule R12 (PRD 10) as the database found it, rendered from the rules
   * catalog like every other violation. {@code other} is null when it cannot be found.
   */
  private Violation overlap(CrewMember crew, RosterPairing pairing, RosterPairing other) {
    List<UUID> pairingIds =
        other == null ? List.of(pairing.getId()) : List.of(pairing.getId(), other.getId());
    return messages.render(
        new Violation(
            "ASSIGNMENT_OVERLAP",
            Severity.ERROR,
            "R12",
            crew.getId(),
            crew.getEmployeeNo(),
            List.of(),
            pairingIds,
            null,
            null,
            null,
            null,
            null,
            Map.of(
                "crew",
                crew.getFullName() + " (" + crew.getEmployeeNo() + ")",
                "pairing",
                pairing.getCode(),
                "otherPairing",
                other == null ? "-" : other.getCode()),
            null));
  }
}
