package com.aerodemo.roster.api.report;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.report.ReportDtos.WorkloadReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/reports")
@Tag(name = "reports")
class ReportController {

  private final WorkloadReportService workload;

  ReportController(WorkloadReportService workload) {
    this.workload = workload;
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
}
