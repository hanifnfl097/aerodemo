package com.aerodemo.roster.api.swap;

import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.persistence.request.SwapStatus;
import com.aerodemo.roster.rules.Position;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Bodies of the swap endpoints (PRD 7.6, 13.9). */
public final class SwapDtos {

  private SwapDtos() {}

  public static final int NOTE_MAX = 300;

  @Schema(name = "SwapRequestCreate")
  public record SwapCreateRequest(
      @Schema(description = "Penugasan pemohon yang ingin dilepas") @NotNull
          UUID requesterAssignmentId,
      @Schema(description = "Kru yang diminta mengambil alih") @NotNull UUID targetCrewMemberId,
      @Schema(description = "Penugasan target yang diambil pemohon sebagai gantinya; boleh kosong")
          UUID counterAssignmentId,
      @Schema(example = "Ada acara keluarga") @Size(max = NOTE_MAX) String reason) {}

  @Schema(name = "SwapApproveRequest")
  public record ApproveRequest(@Schema(example = "Disetujui") @Size(max = NOTE_MAX) String note) {}

  @Schema(name = "SwapRejectRequest")
  public record RejectRequest(
      @Schema(example = "Kru target sudah mendekati batas jam terbang")
          @NotBlank
          @Size(max = NOTE_MAX)
          String note) {}

  /** A party of a swap request (v1.1.0), so that crew can show who asks and who is asked. */
  @Schema(name = "SwapParty")
  public record SwapParty(
      UUID crewMemberId,
      @Schema(example = "AD-1003") String employeeNo,
      @Schema(example = "Rina Kusuma") String fullName) {}

  /** An assignment of a swap request, in the shape crew may see (v1.1.0). */
  @Schema(name = "SwapAssignmentSummary")
  public record SwapAssignmentSummary(
      UUID assignmentId,
      UUID pairingId,
      @Schema(example = "P2701-014") String pairingCode,
      @Schema(example = "CAPTAIN") Position position,
      Instant spanStart,
      Instant spanEnd) {}

  /**
   * A swap request. {@code validationSnapshot} holds {@code atRequest} and, once a scheduler
   * approved, {@code atDecision}: each {@code {checkedAt, errors, warnings, violations[]}}.
   */
  @Schema(name = "SwapRequestResponse")
  public record SwapResponse(
      UUID id,
      UUID requesterCrewMemberId,
      UUID requesterAssignmentId,
      UUID targetCrewMemberId,
      @Schema(nullable = true) UUID counterAssignmentId,
      @Schema(example = "PENDING_PEER") SwapStatus status,
      @Schema(nullable = true) String reason,
      @Schema(nullable = true) JsonNode validationSnapshot,
      Instant expiresAt,
      @Schema(nullable = true) UUID decidedBy,
      @Schema(nullable = true) Instant decidedAt,
      @Schema(nullable = true) String decisionNote,
      Instant createdAt,
      @Schema(example = "0") long version,
      @Schema(description = "Pemohon (v1.1.0)") SwapParty requester,
      @Schema(description = "Kru target (v1.1.0)") SwapParty target,
      @Schema(description = "Penugasan yang dilepas pemohon (v1.1.0)")
          SwapAssignmentSummary requesterAssignment,
      @Schema(nullable = true, description = "Penugasan target yang diambil pemohon (v1.1.0)")
          SwapAssignmentSummary counterAssignment)
      implements ETags.Versioned {}

  /** One assignment of a colleague that may be taken in return (counterAssignmentId). */
  @Schema(name = "SwapOptionAssignment")
  public record SwapOptionAssignment(
      UUID assignmentId,
      UUID pairingId,
      @Schema(example = "P2701-014") String pairingCode,
      Instant spanStart,
      Instant spanEnd) {}

  /** A colleague of the same position who may be asked to take the assignment over. */
  @Schema(name = "SwapOptionCandidate")
  public record SwapOptionCandidate(
      UUID crewMemberId,
      @Schema(example = "AD-1001") String employeeNo,
      @Schema(example = "Fitri Nasution") String fullName,
      @Schema(description = "Penugasan rekan yang boleh diambil sebagai gantinya (opsional)")
          List<SwapOptionAssignment> assignments) {}

  /**
   * What a crew member may choose from when asking to swap one assignment (v1.1.0). No rule is
   * evaluated here; POST /swap-requests decides (SWAP_ILLEGAL).
   */
  @Schema(name = "SwapOptionsResponse")
  public record SwapOptionsResponse(
      UUID assignmentId,
      @Schema(example = "CAPTAIN") Position position,
      @Schema(
              description =
                  "Keberangkatan pertama penugasan ini paling cepat roster.swap.min-notice lagi")
          boolean minNoticeOk,
      List<SwapOptionCandidate> candidates) {}
}
