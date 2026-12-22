package com.aerodemo.roster.api.solver;

import com.aerodemo.roster.api.common.error.ViolationResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.persistence.solver.SolverRunStatus;
import com.aerodemo.roster.rules.Position;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Bodies of the solver endpoints (PRD 13.10, 17.5). */
public final class SolverDtos {

  private SolverDtos() {}

  public static final int DEFAULT_TIME_LIMIT = 60;
  public static final boolean DEFAULT_LOCK_EXISTING = true;
  public static final int DEFAULT_FAIRNESS = 5;

  /** Every field is optional; a missing one takes the PRD 13.10 default. */
  @Schema(name = "SolverRunRequest")
  public record SolverRunRequest(
      @Schema(example = "60", description = "1 sampai 300 detik, default 60") @Min(1) @Max(300)
          Integer timeLimitSeconds,
      @Schema(
              example = "true",
              description = "false melepas penugasan SOLVER periode ini; MANUAL dan SWAP tetap")
          Boolean lockExisting,
      @Valid WeightsRequest weights) {}

  @Schema(name = "SolverWeightsRequest")
  public record WeightsRequest(
      @Schema(example = "5", description = "0 sampai 10, default 5") @Min(0) @Max(10)
          Integer fairness) {}

  /** Parameters as stored with the run, defaults applied. */
  @Schema(name = "SolverRunParams")
  public record ParamsResponse(
      @Schema(example = "60") int timeLimitSeconds,
      @Schema(example = "true") boolean lockExisting,
      WeightsResponse weights) {}

  @Schema(name = "SolverWeights")
  public record WeightsResponse(@Schema(example = "5") int fairness) {}

  @Schema(name = "SolverRunResponse")
  public record SolverRunResponse(
      UUID id,
      UUID rosterPeriodId,
      @Schema(example = "QUEUED") SolverRunStatus status,
      ParamsResponse params,
      UUID requestedBy,
      Instant createdAt,
      @Schema(nullable = true) Instant startedAt,
      @Schema(nullable = true) Instant finishedAt,
      @Schema(nullable = true, description = "Isi PRD 17.5; null sebelum run selesai")
          StatsResponse stats,
      @Schema(example = "0") int suggestionCount,
      @Schema(nullable = true) String errorMessage,
      @Schema(example = "0") long version)
      implements ETags.Versioned {}

  /** {@code stats} of PRD 17.5. */
  @Schema(name = "SolverStats")
  public record StatsResponse(
      @Schema(example = "OPTIMAL") String status,
      boolean optimal,
      double objective,
      double bestBound,
      long wallTimeMs,
      int numVariables,
      int numConstraints,
      int unfilledSlots,
      int suggestions,
      int droppedSuggestions,
      List<UnfillablePairingResponse> unfillablePairings) {}

  /** A pairing no crew can fly because a duty exceeds the FDP limit (ADR 0002). */
  @Schema(name = "UnfillablePairing")
  public record UnfillablePairingResponse(UUID pairingId, @Schema(example = "T7") String code) {}

  @Schema(name = "SolverSuggestion")
  public record SuggestionResponse(
      UUID id,
      UUID pairingId,
      @Schema(example = "P0101") String pairingCode,
      UUID crewMemberId,
      @Schema(example = "CAPTAIN") Position position,
      @Schema(example = "1") int slotNo) {}

  /**
   * Suggestions with the violations of the current roster plus all of them; a violation of a
   * suggestion names its id in {@code assignmentIds}.
   */
  @Schema(name = "SolverSuggestionsResponse")
  public record SuggestionsResponse(
      List<SuggestionResponse> suggestions, List<ViolationResponse> violations) {}

  public enum AcceptMode {
    ALL,
    SELECTED
  }

  @Schema(name = "SolverAcceptRequest")
  public record AcceptRequest(
      @Schema(example = "ALL") @NotNull AcceptMode mode,
      @Schema(description = "Wajib untuk SELECTED, kosong untuk ALL") @Size(max = 2000)
          List<@NotNull UUID> suggestionIds) {}

  /** Why a suggestion was not stored (ADR 0002). */
  public enum RejectionCode {
    /** The position and slot of the pairing are already filled. */
    SLOT_TAKEN,
    /** The crew member already flies the pairing. */
    CREW_TAKEN,
    /** The pairing was cancelled after the run. */
    PAIRING_CANCELLED,
    /** The rule engine reports an ERROR on the current roster. */
    RULE_ERROR
  }

  @Schema(name = "SolverAcceptedSuggestion")
  public record CreatedResponse(UUID suggestionId, UUID assignmentId) {}

  @Schema(name = "SolverRejectedSuggestion")
  public record RejectedResponse(
      UUID suggestionId,
      @Schema(example = "SLOT_TAKEN") RejectionCode code,
      @Schema(description = "Terisi untuk RULE_ERROR") List<ViolationResponse> violations) {}

  @Schema(name = "SolverAcceptResponse")
  public record AcceptResponse(
      List<CreatedResponse> created,
      List<RejectedResponse> rejected,
      @Schema(
              description =
                  "Penugasan SOLVER lama yang dihapus karena run memakai lockExisting=false")
          List<UUID> removedAssignmentIds) {}
}
