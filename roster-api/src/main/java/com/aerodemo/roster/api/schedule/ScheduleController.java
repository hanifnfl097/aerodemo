package com.aerodemo.roster.api.schedule;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.schedule.ScheduleDtos.LimitsResponse;
import com.aerodemo.roster.api.schedule.ScheduleDtos.ScheduleResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "schedule")
class ScheduleController {

  private static final String RANGE =
      " Query from dan to berupa tanggal (default bulan berjalan dalam calendar-zone), rentang"
          + " paling panjang 92 hari.";

  private final ScheduleService service;

  ScheduleController(ScheduleService service) {
    this.service = service;
  }

  @GetMapping("/me/schedule")
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Jadwal kru yang sedang login",
      description =
          "Pairing, duty, leg, dan absensi dari periode yang sudah terbit (PUBLISHED atau"
              + " ARCHIVED)."
              + RANGE
              + " NOT_FOUND bila akun tidak terhubung ke kru.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST
  })
  ScheduleResponse mySchedule(
      @Parameter(example = "2027-01-01") @RequestParam(required = false) LocalDate from,
      @Parameter(example = "2027-01-31") @RequestParam(required = false) LocalDate to) {
    return service.ownSchedule(CurrentUser.get().crewMemberId(), from, to);
  }

  @GetMapping("/me/limits")
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Sisa batas jam terbang kru yang sedang login",
      description =
          "R01 sampai R04 pada akhir hari asOf (default hari ini dalam calendar-zone), dihitung"
              + " dari periode yang sudah terbit. Kru kabin: applicable false dan limits kosong.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  LimitsResponse myLimits(
      @Parameter(example = "2027-01-20") @RequestParam(required = false) LocalDate asOf) {
    return service.ownLimits(CurrentUser.get().crewMemberId(), asOf);
  }

  @GetMapping("/crew-members/{id}/schedule")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Jadwal kru tertentu",
      description =
          "Seperti /me/schedule, termasuk periode DRAFT."
              + RANGE
              + " Kru hanya untuk dirinya sendiri (sama dengan /me/schedule); kru lain NOT_FOUND.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST
  })
  ScheduleResponse crewSchedule(
      @PathVariable UUID id,
      @Parameter(example = "2027-01-01") @RequestParam(required = false) LocalDate from,
      @Parameter(example = "2027-01-31") @RequestParam(required = false) LocalDate to) {
    return service.crewSchedule(id, from, to, CurrentUser.get());
  }

  @GetMapping("/crew-members/{id}/limits")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Sisa batas jam terbang kru tertentu",
      description =
          "Seperti /me/limits, menghitung semua penugasan termasuk periode DRAFT. Kru hanya untuk"
              + " dirinya sendiri (sama dengan /me/limits); kru lain NOT_FOUND.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  LimitsResponse crewLimits(
      @PathVariable UUID id,
      @Parameter(example = "2027-01-20") @RequestParam(required = false) LocalDate asOf) {
    return service.crewLimits(id, asOf, CurrentUser.get());
  }
}
