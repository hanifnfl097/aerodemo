package com.aerodemo.roster.api.flight;

import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.persistence.roster.Flight;
import com.aerodemo.roster.persistence.roster.FlightStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** Bodies of the {@code flights} endpoints (PRD 13.4, columns of PRD 7.4). */
public final class FlightDtos {

  private FlightDtos() {}

  public record FlightRequest(
      @NotNull UUID periodId,
      @Schema(example = "AD301") @NotBlank @Size(max = 8) @Pattern(regexp = "[A-Z0-9]+")
          String flightNo,
      @NotNull UUID originId,
      @NotNull UUID destinationId,
      @Schema(example = "2027-01-05T01:00:00Z") @NotNull Instant schedDeparture,
      @Schema(example = "2027-01-05T02:30:00Z") @NotNull Instant schedArrival,
      @NotNull UUID aircraftTypeId,
      @Schema(example = "SCHEDULED", description = "Default SCHEDULED", nullable = true)
          FlightStatus status) {

    FlightUpdateRequest withoutPeriod() {
      return new FlightUpdateRequest(
          flightNo, originId, destinationId, schedDeparture, schedArrival, aircraftTypeId, status);
    }
  }

  /** PUT body; a flight stays in its period. */
  public record FlightUpdateRequest(
      @Schema(example = "AD301") @NotBlank @Size(max = 8) @Pattern(regexp = "[A-Z0-9]+")
          String flightNo,
      @NotNull UUID originId,
      @NotNull UUID destinationId,
      @Schema(example = "2027-01-05T01:00:00Z") @NotNull Instant schedDeparture,
      @Schema(example = "2027-01-05T02:30:00Z") @NotNull Instant schedArrival,
      @NotNull UUID aircraftTypeId,
      @Schema(example = "SCHEDULED", description = "Default: status saat ini", nullable = true)
          FlightStatus status) {}

  public record FlightResponse(
      UUID id,
      UUID periodId,
      @Schema(example = "AD301") String flightNo,
      UUID originId,
      UUID destinationId,
      Instant schedDeparture,
      Instant schedArrival,
      UUID aircraftTypeId,
      @Schema(example = "SCHEDULED") FlightStatus status,
      @Schema(nullable = true, description = "Pairing yang memuat penerbangan ini") UUID pairingId,
      @Schema(example = "0") long version)
      implements ETags.Versioned {

    static FlightResponse of(Flight f, UUID pairingId) {
      return new FlightResponse(
          f.getId(),
          f.getRosterPeriodId(),
          f.getFlightNo(),
          f.getOriginId(),
          f.getDestinationId(),
          f.getSchedDeparture(),
          f.getSchedArrival(),
          f.getAircraftTypeId(),
          f.getStatus(),
          pairingId,
          f.getVersion());
    }
  }
}
