package com.aerodemo.roster.solver.model;

import com.aerodemo.roster.rules.Pairing;
import com.aerodemo.roster.rules.RosterSnapshot;
import com.aerodemo.roster.rules.RuleEngine;
import com.aerodemo.roster.rules.RulesConfig;
import com.aerodemo.roster.rules.testing.TestRules;
import com.aerodemo.roster.rules.testing.Wib;
import com.aerodemo.roster.solver.model.SolveResult.Proposal;
import com.aerodemo.roster.solver.worker.OrToolsNative;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Assumptions;

/** Shared setup of the solver model tests: one worker, fixed seed (PRD 17.5, 17.6). */
final class SolverFixtures {

  static final RuleEngine ENGINE = RuleEngine.standard();
  static final long UNFILLED_WEIGHT = 100_000;

  private SolverFixtures() {}

  /**
   * Loads OR-Tools, or skips the calling tests on a Windows JDK whose C++ runtime is too old for it
   * (ADR 0002). CI runs on Linux and always executes them.
   */
  static void loadNativeLibraries() {
    Optional<String> problem = OrToolsNative.incompatibility();
    Assumptions.assumeTrue(problem.isEmpty(), () -> problem.orElse(""));
    OrToolsNative.load();
  }

  static SolveParams params(int fairness) {
    return params(fairness, 10);
  }

  static SolveParams params(int fairness, int timeLimitSeconds) {
    return new SolveParams(timeLimitSeconds, fairness, 1, 6, UNFILLED_WEIGHT);
  }

  /** Every pairing of the snapshot is in the period. */
  static SolveResult solve(RosterSnapshot snapshot, SolveParams params) {
    return solve(snapshot, TestRules.defaults(), params);
  }

  static SolveResult solve(RosterSnapshot snapshot, RulesConfig config, SolveParams params) {
    return new RosterSolver(input(snapshot, config, Set.of()), params).solve();
  }

  static SolverInput input(RosterSnapshot snapshot, RulesConfig config, Set<UUID> released) {
    return new SolverInput(
        snapshot, snapshot.pairings().keySet(), released, config, Wib.ZONE, ENGINE);
  }

  /** Crew id per pairing code for the given position's proposals. */
  static Map<String, UUID> crewByPairing(RosterSnapshot snapshot, Collection<Proposal> proposals) {
    return proposals.stream()
        .collect(
            Collectors.toMap(
                p -> snapshot.pairings().get(p.pairingId()).code(), Proposal::crewId, (a, b) -> a));
  }

  static Set<UUID> crewOf(List<Proposal> proposals, Pairing... pairings) {
    Set<UUID> ids = new HashSet<>();
    for (Pairing pairing : pairings) {
      proposals.stream()
          .filter(p -> p.pairingId().equals(pairing.id()))
          .forEach(p -> ids.add(p.crewId()));
    }
    return ids;
  }
}
