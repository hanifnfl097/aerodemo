package com.aerodemo.roster.api.swap;

import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.persistence.request.SwapStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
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
      @Schema(example = "0") long version)
      implements ETags.Versioned {}
}
