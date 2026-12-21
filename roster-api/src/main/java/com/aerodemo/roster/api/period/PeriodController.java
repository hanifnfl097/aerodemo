package com.aerodemo.roster.api.period;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodRequest;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodResponse;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodViolationsResponse;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.rules.Severity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/roster-periods")
@Tag(name = "roster-periods")
class PeriodController {

  private final PeriodService service;
  private final PeriodViolationsService violations;

  PeriodController(PeriodService service, PeriodViolationsService violations) {
    this.service = service;
    this.violations = violations;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(
      summary = "Daftar periode roster",
      description = "Kru hanya melihat periode PUBLISHED. Urutan: startDate, name, status.")
  @ErrorResponses({ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<PeriodResponse> list(
      @RequestParam(required = false) PeriodStatus status, @ParameterObject @Valid PageQuery page) {
    return service.list(status, page, CurrentUser.get());
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Membuat periode roster",
      description = "Status awal DRAFT. Rentang yang tumpang tindih dengan periode lain ditolak.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<PeriodResponse> create(@Valid @RequestBody PeriodRequest request) {
    PeriodResponse created = service.create(request);
    return ResponseEntity.created(URI.create("/api/v1/roster-periods/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(summary = "Detail periode roster", description = "Kru hanya untuk periode PUBLISHED.")
  @ErrorResponses({ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<PeriodResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id, CurrentUser.get()));
  }

  @GetMapping("/{id}/violations")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Validasi seluruh periode",
      description =
          "Menjalankan semua aturan untuk seluruh kru dan pairing periode. Filter opsional"
              + " digabung dengan AND; errors dan warnings menghitung daftar yang dikembalikan.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST
  })
  PeriodViolationsResponse violations(
      @PathVariable UUID id,
      @RequestParam(required = false) Severity severity,
      @RequestParam(required = false) UUID crewMemberId,
      @RequestParam(required = false) String code) {
    return violations.violations(id, severity, crewMemberId, code);
  }
}
