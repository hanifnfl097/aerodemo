package com.aerodemo.roster.api.pairing;

import com.aerodemo.roster.api.common.error.ViolationResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.persistence.roster.FlightStatus;
import com.aerodemo.roster.persistence.roster.PairingStatus;
import com.aerodemo.roster.rules.Position;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Bodies of the {@code pairings} endpoints (PRD 13.4, columns of PRD 7.4). */
public final class PairingDtos {

  private PairingDtos() {}

  /** Leg numbers are smallint columns. */
  private static final int SMALLINT_MAX = 32767;

  public record LegRequest(
      @Schema(example = "7c9e6679-7425-40de-944b-e07fc1f90ae7") @NotNull UUID flightId,
      @Schema(example = "1") @NotNull @Min(1) @Max(SMALLINT_MAX) Integer dutyNo,
      @Schema(example = "1") @NotNull @Min(1) @Max(SMALLINT_MAX) Integer legNo) {}

  public record PairingRequest(
      @NotNull UUID periodId,
      @Schema(example = "P2701-101") @NotBlank @Size(max = 16) String code,
      @NotNull UUID baseAirportId,
      @NotNull UUID aircraftTypeId,
      @NotEmpty List<@Valid @NotNull LegRequest> legs) {}

  public record LegsRequest(@NotEmpty List<@Valid @NotNull LegRequest> legs) {}

  public record LegItem(UUID flightId, int dutyNo, int legNo) {}

  /** List view and audit document: the pairing row, its leg layout and how full it is. */
  public record PairingResponse(
      UUID id,
      UUID periodId,
      @Schema(example = "P2701-014") String code,
      UUID baseAirportId,
      UUID aircraftTypeId,
      Instant spanStart,
      Instant spanEnd,
      @Schema(example = "ACTIVE") PairingStatus status,
      List<LegItem> legs,
      @Schema(example = "6") int requiredSlots,
      @Schema(example = "4") int filledSlots,
      @Schema(example = "0") long version)
      implements ETags.Versioned {}

  public record FlightBrief(
      UUID id,
      @Schema(example = "AD123") String flightNo,
      @Schema(example = "CGK") String origin,
      @Schema(example = "SUB") String destination,
      Instant schedDeparture,
      Instant schedArrival,
      UUID aircraftTypeId,
      FlightStatus status) {}

  public record LegDetail(int legNo, int dutyNo, FlightBrief flight) {}

  /** One duty as a crew group sees it (PRD 7.4, offsets of PRD 10). */
  public record DutyView(
      int dutyNo,
      Instant report,
      Instant release,
      @Schema(example = "435") long fdpMinutes,
      @Schema(example = "290") long flightMinutes,
      List<Integer> legNos) {}

  public record DutiesByGroup(List<DutyView> cockpit, List<DutyView> cabin) {}

  public record ComplementSlot(Position position, int requiredCount) {}

  public record AssignedCrew(
      UUID id,
      UUID crewMemberId,
      @Schema(example = "AD-1003") String employeeNo,
      String fullName,
      Position position,
      int slotNo,
      long version) {}

  public record PairingDetailResponse(
      UUID id,
      UUID periodId,
      @Schema(example = "P2701-014") String code,
      UUID baseAirportId,
      @Schema(example = "CGK") String baseAirport,
      UUID aircraftTypeId,
      @Schema(example = "A320") String aircraftTypeCode,
      Instant spanStart,
      Instant spanEnd,
      PairingStatus status,
      List<LegDetail> legs,
      DutiesByGroup duties,
      List<ComplementSlot> complement,
      List<AssignedCrew> assignments,
      long version)
      implements ETags.Versioned {}

  /**
   * A crew member for the first empty slot of a position (PRD 13.4), judged by a dry run of the
   * rule engine. {@code topViolation} is the first ERROR, else the first WARNING, else absent.
   */
  public record CandidateResponse(
      UUID crewMemberId,
      String fullName,
      @Schema(example = "AD-1003") String employeeNo,
      boolean eligible,
      int errorCount,
      int warningCount,
      @Schema(nullable = true) ViolationResponse topViolation) {}
}
