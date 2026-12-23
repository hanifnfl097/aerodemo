package com.aerodemo.roster.api.report;

import com.aerodemo.roster.rules.Position;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Bodies of the {@code reports} endpoints (PRD 13.12). */
public final class ReportDtos {

  private ReportDtos() {}

  @Schema(name = "WorkloadReport")
  public record WorkloadReport(
      UUID periodId,
      @Schema(example = "2027-01") String periodName,
      @Schema(example = "2027-01-01") LocalDate startDate,
      @Schema(example = "2027-01-31") LocalDate endDate,
      @Schema(description = "Satu baris per kru aktif, urut nomor pegawai") List<CrewWorkload> crew,
      @Schema(description = "Sebaran flightMinutes per posisi") List<PositionWorkload> positions) {}

  @Schema(name = "CrewWorkload")
  public record CrewWorkload(
      UUID crewMemberId,
      @Schema(example = "AD-1008") String employeeNo,
      @Schema(example = "Nama Fiktif") String fullName,
      @Schema(example = "FIRST_OFFICER") Position position,
      @Schema(description = "Jumlah blok leg pairing periode ini", example = "2415")
          long flightMinutes,
      @Schema(description = "Tanggal kalender yang tersentuh duty", example = "12") int dutyDays,
      @Schema(description = "Jumlah FDP semua duty", example = "4980") long fdpMinutes,
      @Schema(description = "Malam di luar base di dalam pairing", example = "3") int layoverNights,
      @Schema(description = "Hari periode tanpa duty dan tanpa absensi", example = "17")
          int daysOff) {}

  @Schema(name = "PositionWorkload")
  public record PositionWorkload(
      @Schema(example = "FIRST_OFFICER") Position position,
      @Schema(example = "6") int crewCount,
      @Schema(description = "flightMinutes terkecil", example = "1210") long min,
      @Schema(description = "flightMinutes terbesar", example = "2650") long max,
      @Schema(description = "Rata-rata flightMinutes", example = "1985.5") double mean,
      @Schema(description = "Simpangan baku populasi flightMinutes", example = "412.37")
          double stdDev) {}
}
