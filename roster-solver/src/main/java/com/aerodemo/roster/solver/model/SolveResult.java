package com.aerodemo.roster.solver.model;

import com.aerodemo.roster.rules.Position;
import java.util.List;
import java.util.UUID;

/**
 * Outcome of one solve (PRD 17.5).
 *
 * @param errorMessage set for INFEASIBLE and FAILED
 */
public record SolveResult(
    Outcome outcome, List<Proposal> proposals, SolveStats stats, String errorMessage) {

  public SolveResult {
    proposals = List.copyOf(proposals);
  }

  /** Mapping of the CP-SAT status (PRD 17.5); STOPPED when the run was cancelled. */
  public enum Outcome {
    SUCCEEDED,
    INFEASIBLE,
    TIMEOUT,
    FAILED,
    STOPPED
  }

  /** One suggested assignment; slot numbers follow PRD 17.2. */
  public record Proposal(UUID pairingId, UUID crewId, Position position, int slotNo) {}

  /** A pairing left empty because a duty is longer than the FDP limit (R05, PRD 17.3). */
  public record UnfillablePairing(UUID pairingId, String code) {}

  /** The {@code stats} of PRD 17.5. */
  public record SolveStats(
      String status,
      boolean optimal,
      double objective,
      double bestBound,
      long wallTimeMs,
      int numVariables,
      int numConstraints,
      int unfilledSlots,
      int suggestions,
      int droppedSuggestions,
      List<UnfillablePairing> unfillablePairings) {

    public SolveStats {
      unfillablePairings = List.copyOf(unfillablePairings);
    }
  }
}
