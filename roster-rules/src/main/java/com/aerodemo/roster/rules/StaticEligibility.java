package com.aerodemo.roster.rules;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The solver's static candidate filter (PRD 17.2): may this crew member take this position on this
 * pairing, given only the assignments they already hold? It runs the existing rules R09 to R13 on a
 * snapshot of that one crew member plus the candidate, so the logic is never copied. Time-based
 * limits (flight time, rest, weekly rest) are left to the solver model and the final engine check.
 *
 * <p>A candidate is excluded by any ERROR that involves the candidate pairing, and also by
 * BASE_MISMATCH: R13 only warns about another base, but the solver proposes crew of the pairing's
 * base only.
 */
public final class StaticEligibility {

  /** The rules this filter applies: R09, R10, R11, R12, R13. */
  public static final List<Rule> RULES =
      List.of(
          new QualificationRule(),
          new CredentialRule(),
          new AbsenceRule(),
          new OverlapRule(),
          new EligibilityRule());

  private static final String BASE_MISMATCH = "BASE_MISMATCH";

  /**
   * @param reasons distinct violation codes that exclude the candidate, in code order; empty when
   *     eligible
   */
  public record Result(List<String> reasons) {
    public Result {
      reasons = List.copyOf(reasons);
    }

    public boolean eligible() {
      return reasons.isEmpty();
    }
  }

  private StaticEligibility() {}

  /**
   * @param snapshot holds the crew member, the pairing and the crew member's existing (locked)
   *     assignments; other crew and pairings are ignored
   */
  public static Result check(
      RosterSnapshot snapshot,
      UUID crewId,
      UUID pairingId,
      Position position,
      RulesConfig config,
      ZoneId zone) {
    Crew crew = Objects.requireNonNull(snapshot.crew().get(crewId), "crew not in snapshot");
    Pairing candidate =
        Objects.requireNonNull(snapshot.pairings().get(pairingId), "pairing not in snapshot");

    Map<UUID, Pairing> pairings = new HashMap<>();
    pairings.put(candidate.id(), candidate);
    List<Assignment> assignments = new ArrayList<>();
    for (Assignment held : snapshot.assignments()) {
      if (held.crewId().equals(crewId) && !held.pairingId().equals(pairingId)) {
        assignments.add(held);
        pairings.put(held.pairingId(), snapshot.pairings().get(held.pairingId()));
      }
    }
    assignments.add(new Assignment(null, pairingId, crewId, position, 1));
    RosterSnapshot own =
        new RosterSnapshot(
            Map.of(crewId, crew),
            pairings,
            assignments,
            snapshot.complementByAircraftType(),
            snapshot.airportCodes());

    RuleInput input = new RuleInput(own, config, zone, Set.of(crewId));
    TreeSet<String> reasons = new TreeSet<>();
    for (Rule rule : RULES) {
      for (Violation violation : rule.evaluate(input)) {
        boolean excludes =
            violation.severity() == Severity.ERROR || BASE_MISMATCH.equals(violation.code());
        if (excludes && violation.pairingIds().contains(pairingId)) {
          reasons.add(violation.code());
        }
      }
    }
    return new Result(new ArrayList<>(reasons));
  }
}
