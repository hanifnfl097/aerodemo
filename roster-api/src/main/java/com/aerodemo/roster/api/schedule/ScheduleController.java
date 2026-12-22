package com.aerodemo.roster.api.schedule;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.schedule.ScheduleDtos.LimitsResponse;
import com.aerodemo.roster.api.schedule.ScheduleDtos.ScheduleResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

  private static final String ICS_EXAMPLE =
      """
      BEGIN:VCALENDAR
      PRODID:-//AeroDemo Airways//Crew Roster//ID
      VERSION:2.0
      CALSCALE:GREGORIAN
      METHOD:PUBLISH
      X-WR-CALNAME:Jadwal AeroDemo
      X-WR-TIMEZONE:Asia/Jakarta
      BEGIN:VEVENT
      UID:3f6c1d2e-8a51-4c1b-9e57-0d4f5b7a9c21-d1@aerodemo.example
      DTSTAMP:20270102T030000Z
      DTSTART:20270104T230000Z
      DTEND:20270105T064500Z
      SUMMARY:P2701-T1-2 CPT: CGK-KNO-CGK
      LOCATION:CGK
      DESCRIPTION:AD101 CGK 05 Jan 07:00 WIB - KNO 05 Jan 09:45 WIB\\nAD102 KNO 05 Jan 10:30 WI
       B - CGK 05 Jan 13:15 WIB
      END:VEVENT
      END:VCALENDAR
      """;

  private final ScheduleService service;
  private final IcalExportService ical;

  ScheduleController(ScheduleService service, IcalExportService ical) {
    this.service = service;
    this.ical = ical;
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

  @GetMapping("/me/schedule.ics")
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Ekspor jadwal kru sebagai berkas iCal",
      description =
          "Berkas kalender RFC 5545 (text/calendar) dari periode yang sudah terbit: satu VEVENT per"
              + " duty (report sampai release, UTC) dan satu VEVENT sepanjang hari per absensi. UID"
              + " stabil antar ekspor, jadi aplikasi kalender memperbarui, bukan menggandakan."
              + " Query from dan to berupa tanggal (default bulan berjalan dalam calendar-zone),"
              + " rentang paling panjang 366 hari. NOT_FOUND bila akun tidak terhubung ke kru.")
  @ApiResponse(
      responseCode = "200",
      description = "Berkas jadwal-<employeeNo>-<from>-<to>.ics",
      content =
          @Content(
              mediaType = "text/calendar",
              schema = @Schema(type = "string", example = ICS_EXAMPLE)))
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST
  })
  ResponseEntity<byte[]> myScheduleIcs(
      @Parameter(example = "2027-01-01") @RequestParam(required = false) LocalDate from,
      @Parameter(example = "2027-01-31") @RequestParam(required = false) LocalDate to) {
    IcalExportService.Export export = ical.export(CurrentUser.get().crewMemberId(), from, to);
    return ResponseEntity.ok()
        .contentType(new MediaType("text", "calendar", StandardCharsets.UTF_8))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename(export.fileName()).build().toString())
        .body(export.content().getBytes(StandardCharsets.UTF_8));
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
