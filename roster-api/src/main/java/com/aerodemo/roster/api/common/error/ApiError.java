package com.aerodemo.roster.api.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** Error body shared by every endpoint (PRD 12). Empty parts are left out of the JSON. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(name = "ApiError", description = "Format galat seragam (PRD 12)")
public record ApiError(
    @Schema(example = "409") int status,
    @Schema(example = "VERSION_CONFLICT") String code,
    @Schema(example = "Data sudah diubah pengguna lain. Muat ulang lalu coba lagi.") String message,
    @Schema(example = "b1c6f0d2-1a5e-4f0a-9b0e-3c1d2a7f9e11") String requestId,
    @Schema(example = "2027-01-05T03:15:00Z") Instant timestamp,
    List<FieldIssue> details,
    @Schema(
            description =
                "Pada ASSIGNMENT_REJECTED dan PAIRING_INVALID (bila penyebabnya pelanggaran aturan)")
        List<ViolationResponse> violations,
    @Schema(description = "Hanya pada VERSION_CONFLICT", example = "4") Long currentVersion) {

  /** One invalid input: a body field, query parameter or header, with the problem in Indonesian. */
  public record FieldIssue(
      @Schema(example = "username") String field, @Schema(example = "wajib diisi") String issue) {}
}
