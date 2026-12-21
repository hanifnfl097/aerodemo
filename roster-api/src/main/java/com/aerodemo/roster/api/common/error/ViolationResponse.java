package com.aerodemo.roster.api.common.error;

import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A rule violation as the API shows it (PRD 11 example). Empty parts are left out of the JSON;
 * {@code actual} and {@code limit} are decimal hours when {@code unit} is HOURS.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@Schema(name = "Violation", description = "Pelanggaran aturan beserta penjelasannya")
public record ViolationResponse(
    @Schema(example = "FDP_EXCEEDED") String code,
    @Schema(example = "ERROR") Severity severity,
    @Schema(example = "R05") String ruleId,
    CrewRef crew,
    List<UUID> assignmentIds,
    List<UUID> pairingIds,
    Instant windowStart,
    Instant windowEnd,
    @Schema(example = "14.5") BigDecimal actual,
    @Schema(example = "14") BigDecimal limit,
    @Schema(example = "HOURS") String unit,
    @Schema(
            example =
                "Duty Budi Santoso (AD-1003) pada 6 Jan 2027 berlangsung 14 jam 30 menit (lapor 6"
                    + " Jan 2027 04:00 WIB, bebas tugas 6 Jan 2027 18:30 WIB), melebihi batas FDP 14"
                    + " jam (R05).")
        String message) {

  /** The crew member a violation is about; absent for pairing-level violations. */
  @Schema(name = "ViolationCrew")
  public record CrewRef(UUID id, @Schema(example = "AD-1003") String employeeNo, String fullName) {}

  /** {@code fullName} is null when the crew member is unknown to the caller. */
  public static ViolationResponse of(Violation v, String fullName) {
    return new ViolationResponse(
        v.code(),
        v.severity(),
        v.ruleId(),
        v.crewId() == null ? null : new CrewRef(v.crewId(), v.employeeNo(), fullName),
        v.assignmentIds(),
        v.pairingIds(),
        v.windowStart(),
        v.windowEnd(),
        v.actual(),
        v.limit(),
        v.unit(),
        v.message());
  }
}
