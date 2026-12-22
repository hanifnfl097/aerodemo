package com.aerodemo.roster.api.assignment;

import com.aerodemo.roster.api.common.error.ViolationResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.persistence.assignment.Assignment;
import com.aerodemo.roster.persistence.assignment.AssignmentSource;
import com.aerodemo.roster.rules.Position;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Bodies of the {@code assignments} endpoints (PRD 13.5, columns of PRD 7.5). */
public final class AssignmentDtos {

  private AssignmentDtos() {}

  /** Bounds of {@code changeReason} on a PUBLISHED period (PRD 13.5 step 2). */
  static final int REASON_MIN = 5;

  static final int REASON_MAX = 200;

  public record AssignmentRequest(
      @NotNull UUID pairingId,
      @NotNull UUID crewMemberId,
      @Schema(example = "CAPTAIN") @NotNull Position position,
      @Schema(example = "1") @NotNull @Min(1) @Max(32767) Integer slotNo,
      @Schema(description = "Wajib 5 sampai 200 karakter bila periode PUBLISHED", nullable = true)
          @Size(min = REASON_MIN, max = REASON_MAX)
          String changeReason) {}

  public record AssignmentUpdateRequest(
      @Schema(example = "0b6f3c1e-5d2a-4a8e-9f61-2c7d8e9a1b34") @NotNull UUID crewMemberId,
      @Schema(description = "Wajib 5 sampai 200 karakter bila periode PUBLISHED", nullable = true)
          @Size(min = REASON_MIN, max = REASON_MAX)
          String changeReason) {}

  public record AssignmentResponse(
      UUID id,
      UUID pairingId,
      UUID crewMemberId,
      @Schema(example = "CAPTAIN") Position position,
      @Schema(example = "1") int slotNo,
      @Schema(example = "MANUAL") AssignmentSource source,
      Instant spanStart,
      Instant spanEnd,
      @Schema(example = "0") long version,
      @Schema(description = "Pelanggaran WARNING; hanya pada POST dan PUT")
          List<ViolationResponse> warnings)
      implements ETags.Versioned {

    static AssignmentResponse of(Assignment a, List<ViolationResponse> warnings) {
      return new AssignmentResponse(
          a.getId(),
          a.getPairingId(),
          a.getCrewMemberId(),
          a.getPosition(),
          a.getSlotNo(),
          a.getSource(),
          a.getSpanStart(),
          a.getSpanEnd(),
          a.getVersion(),
          warnings);
    }
  }

  /** Result of {@code POST /assignments/validate}; always 200. */
  public record ValidationResult(
      boolean allowed,
      @Schema(example = "1") int errors,
      @Schema(example = "0") int warnings,
      List<ViolationResponse> violations) {}

  /** Audit document: the assignment plus the reason on a PUBLISHED period (PRD 15.2). */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record AuditView(
      UUID id,
      UUID pairingId,
      UUID crewMemberId,
      Position position,
      int slotNo,
      AssignmentSource source,
      Instant spanStart,
      Instant spanEnd,
      long version,
      String changeReason) {

    static AuditView of(Assignment a, String changeReason) {
      return new AuditView(
          a.getId(),
          a.getPairingId(),
          a.getCrewMemberId(),
          a.getPosition(),
          a.getSlotNo(),
          a.getSource(),
          a.getSpanStart(),
          a.getSpanEnd(),
          a.getVersion(),
          changeReason);
    }
  }
}
