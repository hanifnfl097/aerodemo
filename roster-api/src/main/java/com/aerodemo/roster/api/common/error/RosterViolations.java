package com.aerodemo.roster.api.common.error;

import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Violations the API raises itself, outside the rule engine. Texts follow PRD 9. */
@Component
public class RosterViolations {

  public static final String ASSIGNMENT_OVERLAP = "ASSIGNMENT_OVERLAP";

  private final ApiMessages messages;

  RosterViolations(ApiMessages messages) {
    this.messages = messages;
  }

  /** What the overlap message names; {@code other*} may be null when it cannot be found. */
  public record OverlapFacts(
      UUID crewMemberId,
      String fullName,
      String employeeNo,
      UUID pairingId,
      String pairingCode,
      UUID otherPairingId,
      String otherPairingCode) {}

  /**
   * The database refused overlapping duties of one crew member ({@code ex_assignment_no_overlap},
   * PRD 13.5 step 7), rule R12 of PRD 10.
   */
  public Violation overlap(OverlapFacts facts) {
    Map<String, String> params =
        Map.of(
            "crew",
            facts.fullName() + " (" + facts.employeeNo() + ")",
            "pairing",
            facts.pairingCode(),
            "otherPairing",
            facts.otherPairingCode() == null ? "-" : facts.otherPairingCode());
    List<UUID> pairingIds =
        facts.otherPairingId() == null
            ? List.of(facts.pairingId())
            : List.of(facts.pairingId(), facts.otherPairingId());
    return new Violation(
        ASSIGNMENT_OVERLAP,
        Severity.ERROR,
        "R12",
        facts.crewMemberId(),
        facts.employeeNo(),
        List.of(),
        pairingIds,
        null,
        null,
        null,
        null,
        null,
        params,
        messages.violation(ASSIGNMENT_OVERLAP, params));
  }
}
