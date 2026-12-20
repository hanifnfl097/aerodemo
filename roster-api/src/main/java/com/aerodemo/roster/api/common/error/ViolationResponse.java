package com.aerodemo.roster.api.common.error;

import com.aerodemo.roster.rules.Severity;
import com.aerodemo.roster.rules.Violation;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A rule violation as the API shows it (PRD 9, 11, 12). Empty parts are left out of the JSON. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@Schema(name = "Violation", description = "Pelanggaran aturan beserta penjelasannya")
public record ViolationResponse(
    @Schema(example = "ASSIGNMENT_OVERLAP") String code,
    @Schema(example = "ERROR") Severity severity,
    @Schema(example = "R12") String ruleId,
    UUID crewMemberId,
    @Schema(example = "AD-1001") String employeeNo,
    List<UUID> assignmentIds,
    List<UUID> pairingIds,
    Instant windowStart,
    Instant windowEnd,
    BigDecimal actual,
    BigDecimal limit,
    @Schema(example = "HOURS") String unit,
    Map<String, String> params,
    @Schema(example = "Kru sudah bertugas pada pairing lain yang waktunya tumpang tindih.")
        String message) {

  public static ViolationResponse of(Violation v) {
    return new ViolationResponse(
        v.code(),
        v.severity(),
        v.ruleId(),
        v.crewId(),
        v.employeeNo(),
        v.assignmentIds(),
        v.pairingIds(),
        v.windowStart(),
        v.windowEnd(),
        v.actual(),
        v.limit(),
        v.unit(),
        v.params(),
        v.message());
  }

  public static List<ViolationResponse> of(List<Violation> violations) {
    return violations.stream().map(ViolationResponse::of).toList();
  }
}
