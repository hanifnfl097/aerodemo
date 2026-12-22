package com.aerodemo.roster.api.leave;

import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.leave.LeaveConflicts.Conflict;
import com.aerodemo.roster.persistence.request.LeaveRequest;
import com.aerodemo.roster.persistence.request.LeaveStatus;
import com.aerodemo.roster.rules.AbsenceType;
import com.aerodemo.roster.rules.Position;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Bodies of the leave endpoints (PRD 7.6, 13.8). */
public final class LeaveDtos {

  private LeaveDtos() {}

  public static final int NOTE_MAX = 300;

  @Schema(name = "LeaveRequestCreate")
  public record LeaveCreateRequest(
      @Schema(example = "ANNUAL_LEAVE", description = "ANNUAL_LEAVE, TRAINING, atau OTHER") @NotNull
          AbsenceType type,
      @Schema(example = "2027-01-20") @NotNull LocalDate startDate,
      @Schema(example = "2027-01-22", description = "Inklusif") @NotNull LocalDate endDate,
      @Schema(example = "Acara keluarga") @Size(max = NOTE_MAX) String reason) {}

  @Schema(name = "LeaveApproveRequest")
  public record ApproveRequest(
      @Schema(example = "Selamat berlibur") @Size(max = NOTE_MAX) String note) {}

  @Schema(name = "LeaveRejectRequest")
  public record RejectRequest(
      @Schema(example = "Kru pengganti tidak tersedia") @NotBlank @Size(max = NOTE_MAX)
          String note) {}

  /** An assignment inside the requested dates (PRD 13.8 {@code conflicts[]}). */
  @Schema(name = "LeaveConflict")
  public record ConflictResponse(
      UUID assignmentId,
      UUID pairingId,
      @Schema(example = "P2701-T1-1") String pairingCode,
      @Schema(example = "CAPTAIN") Position position,
      Instant spanStart,
      Instant spanEnd) {

    static ConflictResponse of(Conflict c) {
      return new ConflictResponse(
          c.assignmentId(),
          c.pairingId(),
          c.pairingCode(),
          c.position(),
          c.spanStart(),
          c.spanEnd());
    }
  }

  /**
   * A leave request. {@code conflicts} is filled on create and on the detail of a PENDING request;
   * lists leave it empty.
   */
  @Schema(name = "LeaveRequestResponse")
  public record LeaveResponse(
      UUID id,
      UUID crewMemberId,
      @Schema(example = "ANNUAL_LEAVE") AbsenceType type,
      @Schema(example = "2027-01-20") LocalDate startDate,
      @Schema(example = "2027-01-22") LocalDate endDate,
      @Schema(nullable = true) String reason,
      @Schema(example = "PENDING") LeaveStatus status,
      @Schema(nullable = true) UUID decidedBy,
      @Schema(nullable = true) Instant decidedAt,
      @Schema(nullable = true) String decisionNote,
      Instant createdAt,
      List<ConflictResponse> conflicts,
      @Schema(example = "0") long version)
      implements ETags.Versioned {

    static LeaveResponse of(LeaveRequest l, List<Conflict> conflicts) {
      return new LeaveResponse(
          l.getId(),
          l.getCrewMemberId(),
          l.getType(),
          l.getStartDate(),
          l.getEndDate(),
          l.getReason(),
          l.getStatus(),
          l.getDecidedBy(),
          l.getDecidedAt(),
          l.getDecisionNote(),
          l.getCreatedAt(),
          conflicts.stream().map(ConflictResponse::of).toList(),
          l.getVersion());
    }
  }
}
