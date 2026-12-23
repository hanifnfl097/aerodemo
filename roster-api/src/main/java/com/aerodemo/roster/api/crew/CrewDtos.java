package com.aerodemo.roster.api.crew;

import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.persistence.crew.CrewStatus;
import com.aerodemo.roster.rules.AbsenceType;
import com.aerodemo.roster.rules.CredentialType;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RoleGroup;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/** Bodies of the {@code crew} endpoints (PRD 13.3, columns of PRD 7.3). */
public final class CrewDtos {

  private CrewDtos() {}

  public record CrewMemberResponse(
      UUID id,
      @Schema(example = "AD-1003") String employeeNo,
      @Schema(example = "Sari Wibowo") String fullName,
      @Schema(example = "COCKPIT") RoleGroup roleGroup,
      @Schema(example = "CAPTAIN") Position position,
      UUID baseAirportId,
      @Schema(example = "ACTIVE") CrewStatus status,
      @Schema(example = "2018-03-01") LocalDate hiredOn,
      @Schema(example = "0") long version)
      implements ETags.Versioned {}

  /**
   * Used for both POST and PUT. {@code roleGroup} must match the position (PRD 7: CAPTAIN and
   * FIRST_OFFICER are COCKPIT, PURSER and FLIGHT_ATTENDANT are CABIN).
   */
  public record CrewMemberRequest(
      @Schema(example = "AD-1100") @NotBlank @Size(max = 12) String employeeNo,
      @Schema(example = "Nama Fiktif") @NotBlank @Size(max = 120) String fullName,
      @Schema(example = "CABIN") @NotNull RoleGroup roleGroup,
      @Schema(example = "FLIGHT_ATTENDANT") @NotNull Position position,
      @NotNull UUID baseAirportId,
      @Schema(example = "ACTIVE", description = "Default ACTIVE pada POST", nullable = true)
          CrewStatus status,
      @Schema(example = "2026-11-01") @NotNull LocalDate hiredOn) {}

  public record QualificationResponse(
      UUID id,
      UUID aircraftTypeId,
      @Schema(example = "2020-01-01") LocalDate validFrom,
      @Schema(example = "2030-12-31", nullable = true) LocalDate validUntil,
      @Schema(example = "0") long version)
      implements ETags.Versioned {}

  public record QualificationRequest(
      @NotNull UUID aircraftTypeId,
      @Schema(example = "2027-01-10") @NotNull LocalDate validFrom,
      @Schema(example = "2030-12-31", nullable = true, description = "Kosong berarti tanpa batas")
          LocalDate validUntil) {}

  public record CredentialResponse(
      UUID id,
      @Schema(example = "MEDICAL") CredentialType type,
      @Schema(example = "2026-01-20") LocalDate validFrom,
      @Schema(example = "2027-01-20") LocalDate validUntil,
      @Schema(example = "LIC-04821", nullable = true) String referenceNo,
      @Schema(
              example = "31",
              description =
                  "Hari dari hari ini (zona roster.calendar-zone) sampai validUntil; negatif bila"
                      + " sudah lewat")
          long daysUntilExpiry,
      @Schema(example = "0") long version)
      implements ETags.Versioned {}

  /** Used for both POST and PUT. */
  public record CredentialRequest(
      @Schema(example = "MEDICAL") @NotNull CredentialType type,
      @Schema(example = "2027-01-20") @NotNull LocalDate validFrom,
      @Schema(example = "2028-01-20") @NotNull LocalDate validUntil,
      @Schema(example = "LIC-04821", nullable = true) @Size(max = 40) String referenceNo) {}

  public record AbsenceResponse(
      UUID id,
      @Schema(example = "ANNUAL_LEAVE") AbsenceType type,
      @Schema(example = "2027-01-12") LocalDate startDate,
      @Schema(example = "2027-01-14", description = "Inklusif") LocalDate endDate,
      @Schema(nullable = true, description = "Terisi bila berasal dari cuti yang disetujui")
          UUID leaveRequestId,
      @Schema(example = "Pelatihan simulator", nullable = true) String note,
      @Schema(example = "0") long version)
      implements ETags.Versioned {}

  public record AbsenceRequest(
      @Schema(example = "TRAINING") @NotNull AbsenceType type,
      @Schema(example = "2027-01-20") @NotNull LocalDate startDate,
      @Schema(example = "2027-01-21", description = "Inklusif") @NotNull LocalDate endDate,
      @Schema(example = "Pelatihan simulator", nullable = true) @Size(max = 200) String note) {}
}
