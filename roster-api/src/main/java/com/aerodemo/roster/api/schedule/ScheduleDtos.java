package com.aerodemo.roster.api.schedule;

import com.aerodemo.roster.rules.AbsenceType;
import com.aerodemo.roster.rules.Position;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Bodies of the {@code schedule} endpoints (PRD 13.6). */
public final class ScheduleDtos {

  private ScheduleDtos() {}

  @Schema(name = "ScheduleResponse")
  public record ScheduleResponse(
      UUID crewMemberId,
      @Schema(example = "2027-01-01") LocalDate from,
      @Schema(example = "2027-01-31") LocalDate to,
      List<ScheduleItem> items,
      List<ScheduleAbsence> absences) {}

  @Schema(name = "ScheduleItem")
  public record ScheduleItem(
      @Schema(description = "Penugasan kru ini; dipakai sebagai requesterAssignmentId tukar jadwal")
          UUID assignmentId,
      UUID pairingId,
      @Schema(example = "P2701-014") String pairingCode,
      UUID periodId,
      @Schema(example = "FIRST_OFFICER") Position position,
      List<ScheduleDuty> duties,
      @Schema(
              description =
                  "Rekan lain di pairing ini (tanpa kru yang jadwalnya diminta), urut posisi lalu"
                      + " nomor pegawai (v1.3.0, ADR 0002 butir 86)")
          List<ScheduleCrewmate> crewmates) {}

  /**
   * Another crew member on the same pairing (v1.3.0): only what a colleague needs to know who they
   * fly with. Schedules, limits, credentials and absences of colleagues stay closed.
   */
  @Schema(name = "ScheduleCrewmate")
  public record ScheduleCrewmate(
      @Schema(example = "CAPTAIN") Position position,
      @Schema(example = "AD-1001") String employeeNo,
      @Schema(example = "Fitri Nasution") String fullName) {}

  @Schema(name = "ScheduleDuty")
  public record ScheduleDuty(
      @Schema(example = "1") int dutyNo,
      Instant report,
      Instant release,
      @Schema(example = "435") long fdpMinutes,
      @Schema(example = "290") long flightMinutes,
      List<ScheduleLeg> legs) {}

  @Schema(name = "ScheduleLeg")
  public record ScheduleLeg(
      @Schema(example = "AD201") String flightNo,
      @Schema(example = "CGK") String origin,
      @Schema(example = "SUB") String destination,
      Instant departure,
      Instant arrival) {}

  @Schema(name = "ScheduleAbsence")
  public record ScheduleAbsence(
      @Schema(example = "ANNUAL_LEAVE") AbsenceType type,
      @Schema(example = "2027-01-20") LocalDate startDate,
      @Schema(example = "2027-01-22") LocalDate endDate) {}

  @Schema(name = "LimitsResponse")
  public record LimitsResponse(
      UUID crewMemberId,
      @Schema(example = "2027-01-20") LocalDate asOf,
      @Schema(description = "false untuk kru kabin; limits kosong") boolean applicable,
      List<LimitUsage> limits) {}

  @Schema(name = "LimitUsage")
  public record LimitUsage(
      @Schema(example = "FLIGHT_TIME_7D") String code,
      @Schema(example = "Jam terbang 7 hari") String label,
      @Schema(example = "1620") long usedMinutes,
      @Schema(example = "1800") long limitMinutes,
      @Schema(example = "180", description = "Negatif bila batas terlampaui") long remainingMinutes,
      Instant windowStart,
      Instant windowEnd) {}
}
