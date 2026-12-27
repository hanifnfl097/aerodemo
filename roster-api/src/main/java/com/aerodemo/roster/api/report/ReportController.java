package com.aerodemo.roster.api.report;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.report.ReportDtos.WorkloadReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/reports")
@Tag(name = "reports")
class ReportController {

  private static final String CSV_EXAMPLE =
      "Kode pairing,Lapor,Bebas tugas,Rute,Tipe pesawat,Posisi,Nomor pegawai,Nama,Menit terbang\r\n"
          + "P2701-T1-1,2027-01-04 06:00,2027-01-04 13:45,CGK-KNO-CGK,A320,Kapten,AD-1003,"
          + "Fitri Nasution,330\r\n";

  private final WorkloadReportService workload;
  private final RosterCsvExportService rosterCsv;

  ReportController(WorkloadReportService workload, RosterCsvExportService rosterCsv) {
    this.workload = workload;
    this.rosterCsv = rosterCsv;
  }

  @GetMapping("/workload")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Laporan beban kerja per kru",
      description =
          "Per kru aktif pada periode periodId (status apa pun): flightMinutes (blok leg),"
              + " dutyDays (tanggal kalender yang tersentuh duty), fdpMinutes, layoverNights"
              + " (malam di luar base di dalam pairing), dan daysOff (hari periode tanpa duty dan"
              + " tanpa absensi). Per posisi: min, max, mean, dan stdDev (populasi) dari"
              + " flightMinutes. Duty dihitung dengan kalkulator rule engine.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST
  })
  WorkloadReport workload(
      @Parameter(description = "Periode roster", required = true) @RequestParam UUID periodId) {
    return workload.workload(periodId);
  }

  @GetMapping("/roster.csv")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Ekspor roster satu periode sebagai CSV",
      description =
          "Satu baris per penugasan di pairing aktif periode periodId (status apa pun), urut waktu"
              + " lapor, kode pairing, posisi, lalu nomor pegawai. Kolom: kode pairing, lapor dan"
              + " bebas tugas (duty pertama dan terakhir sesuai kelompok peran slot, format"
              + " yyyy-MM-dd HH:mm dalam calendar-zone), rute, tipe pesawat, posisi, nomor pegawai,"
              + " nama, dan menit terbang (blok leg). RFC 4180: pemisah koma, baris CRLF, diawali"
              + " BOM UTF-8. Sel yang diawali = + - @, tab, atau CR diberi awalan apostrof agar"
              + " tidak dijalankan sebagai rumus. Periode tanpa penugasan hanya berisi judul kolom.")
  @ApiResponse(
      responseCode = "200",
      description = "Berkas roster-<startDate>-<endDate>.csv",
      content =
          @Content(
              mediaType = "text/csv",
              schema = @Schema(type = "string", example = CSV_EXAMPLE)))
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST
  })
  ResponseEntity<byte[]> rosterCsv(
      @Parameter(description = "Periode roster", required = true) @RequestParam UUID periodId) {
    RosterCsvExportService.Export export = rosterCsv.export(periodId);
    return ResponseEntity.ok()
        .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename(export.fileName()).build().toString())
        .body(export.content().getBytes(StandardCharsets.UTF_8));
  }
}
