package com.aerodemo.roster.api.period;

import com.aerodemo.roster.api.common.error.ViolationResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.persistence.roster.RosterPeriod;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Bodies of the {@code roster-periods} endpoints (PRD 13.4, columns of PRD 7.4). */
public final class PeriodDtos {

  private PeriodDtos() {}

  @Schema(name = "PeriodRequest")
  public record PeriodRequest(
      @Schema(example = "2027-02") @NotBlank @Size(max = 60) String name,
      @Schema(example = "2027-02-01") @NotNull LocalDate startDate,
      @Schema(example = "2027-02-28") @NotNull LocalDate endDate) {}

  @Schema(name = "PeriodResponse")
  public record PeriodResponse(
      UUID id,
      @Schema(example = "2027-01") String name,
      @Schema(example = "2027-01-01") LocalDate startDate,
      @Schema(example = "2027-01-31") LocalDate endDate,
      @Schema(example = "DRAFT") PeriodStatus status,
      @Schema(nullable = true) Instant publishedAt,
      @Schema(nullable = true) UUID publishedBy,
      @Schema(example = "0") long version)
      implements ETags.Versioned {

    public static PeriodResponse of(RosterPeriod p) {
      return new PeriodResponse(
          p.getId(),
          p.getName(),
          p.getStartDate(),
          p.getEndDate(),
          p.getStatus(),
          p.getPublishedAt(),
          p.getPublishedBy(),
          p.getVersion());
    }
  }

  /** Whole-period validation (PRD 13.3): counts of the listed violations, then the list. */
  public record PeriodViolationsResponse(
      @Schema(example = "0") int errors,
      @Schema(example = "37") int warnings,
      List<ViolationResponse> violations) {}

  @Schema(name = "PeriodReopenRequest")
  public record ReopenRequest(
      @Schema(example = "Koreksi jadwal karena perubahan armada")
          @NotBlank
          @Size(min = 5, max = 200)
          String reason) {}

  /** The {@code after} of a PERIOD_REOPENED audit event: the period and the reason. */
  public record ReopenAudit(PeriodResponse period, String reason) {}

  @Schema(name = "PeriodSummaryResponse")
  public record PeriodSummaryResponse(
      UUID periodId,
      @Schema(example = "DRAFT") PeriodStatus status,
      @Schema(example = "120", description = "Pairing ACTIVE pada periode") int pairings,
      SlotCounts slots,
      @Schema(example = "0") int errors,
      @Schema(example = "137") int warnings,
      @Schema(description = "Kru yang punya penugasan, urut nomor pegawai") List<CrewHours> crew) {}

  @Schema(name = "PeriodSlotCounts")
  public record SlotCounts(
      @Schema(example = "540", description = "Kursi menurut komplemen") int required,
      @Schema(example = "146") int filled) {}

  @Schema(name = "PeriodCrewHours")
  public record CrewHours(
      UUID crewMemberId,
      @Schema(example = "AD-1001") String employeeNo,
      String fullName,
      @Schema(example = "5") int assignments,
      @Schema(
              example = "1620",
              description = "Jam blok leg yang berangkat dalam tanggal periode, dalam menit")
          long flightMinutes) {}
}
