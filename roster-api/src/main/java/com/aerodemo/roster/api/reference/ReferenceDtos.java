package com.aerodemo.roster.api.reference;

import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.rules.Position;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Bodies of the {@code reference} endpoints (PRD 13.2, columns of PRD 7.1). */
public final class ReferenceDtos {

  private ReferenceDtos() {}

  public record AirportResponse(
      UUID id,
      @Schema(example = "CGK") String iataCode,
      @Schema(example = "WIII", nullable = true) String icaoCode,
      @Schema(example = "Soekarno-Hatta International Airport") String name,
      @Schema(example = "Tangerang") String city,
      @Schema(example = "Asia/Jakarta") String timezone,
      @Schema(example = "0") long version)
      implements ETags.Versioned {}

  /** Used for both POST and PUT; codes are stored in upper case. */
  public record AirportRequest(
      @Schema(example = "LOP") @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") String iataCode,
      @Schema(example = "WADL", nullable = true) @Pattern(regexp = "^[A-Za-z]{4}$") String icaoCode,
      @Schema(example = "Bandara Fiktif Lombok") @NotBlank @Size(max = 120) String name,
      @Schema(example = "Praya") @NotBlank @Size(max = 80) String city,
      @Schema(example = "Asia/Makassar", description = "Nama zona IANA") @NotBlank @Size(max = 64)
          String timezone) {}

  public record ComplementItem(
      @Schema(example = "FLIGHT_ATTENDANT") @NotNull Position position,
      @Schema(example = "3") @NotNull @Positive @Max(Short.MAX_VALUE) Integer requiredCount) {}

  public record AircraftTypeResponse(
      UUID id,
      @Schema(example = "A320") String code,
      @Schema(example = "Airbus A320 (fiktif)") String name,
      @Schema(description = "Urut menurut posisi") List<ComplementItem> complements,
      @Schema(example = "0") long version)
      implements ETags.Versioned {}

  /** Used for both POST and PUT; the complement has its own endpoint. */
  public record AircraftTypeRequest(
      @Schema(example = "A321") @NotBlank @Size(max = 10) String code,
      @Schema(example = "Airbus A321 (fiktif)") @NotBlank @Size(max = 80) String name) {}
}
