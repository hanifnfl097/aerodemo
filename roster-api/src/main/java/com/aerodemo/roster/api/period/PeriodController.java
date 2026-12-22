package com.aerodemo.roster.api.period;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.idempotency.IdempotencyService;
import com.aerodemo.roster.api.idempotency.IdempotencyService.Outcome;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodRequest;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodResponse;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodSummaryResponse;
import com.aerodemo.roster.api.period.PeriodDtos.PeriodViolationsResponse;
import com.aerodemo.roster.api.period.PeriodDtos.ReopenRequest;
import com.aerodemo.roster.persistence.roster.PeriodStatus;
import com.aerodemo.roster.rules.Severity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
import org.springframework.web.bind.annotation.RequestHeader;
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
  private final PeriodLifecycleService lifecycle;
  private final PeriodSummaryService summaries;

  PeriodController(
      PeriodService service,
      PeriodViolationsService violations,
      PeriodLifecycleService lifecycle,
      PeriodSummaryService summaries) {
    this.service = service;
    this.violations = violations;
    this.lifecycle = lifecycle;
    this.summaries = summaries;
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

  @GetMapping("/{id}/summary")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Ringkasan periode",
      description =
          "Jumlah pairing ACTIVE, kursi menurut komplemen dan yang terisi, jumlah ERROR dan"
              + " WARNING periode, serta jam terbang tiap kru yang bertugas.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  PeriodSummaryResponse summary(@PathVariable UUID id) {
    return summaries.summary(id);
  }

  @PostMapping("/{id}/publish")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Menerbitkan periode",
      description =
          "DRAFT menjadi PUBLISHED bila tidak ada pelanggaran ERROR dan, bila"
              + " publish.require-full-complement aktif, tidak ada COMPLEMENT_INCOMPLETE."
              + " Mengirim notifikasi ROSTER_PUBLISHED ke kru yang bertugas. Wajib If-Match;"
              + " mendukung Idempotency-Key.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.PERIOD_HAS_ERRORS,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED,
    ErrorCode.IDEMPOTENCY_KEY_REUSED
  })
  ResponseEntity<PeriodResponse> publish(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Parameter(description = "Kunci idempotensi dari klien")
          @RequestHeader(name = IdempotencyService.HEADER, required = false)
          String idempotencyKey) {
    Outcome<PeriodResponse> outcome =
        lifecycle.publish(id, ETags.expectedVersion(ifMatch), idempotencyKey);
    ResponseEntity.BodyBuilder response =
        ResponseEntity.ok().eTag(ETags.of(outcome.body().version()));
    if (outcome.replayed()) {
      response.header(IdempotencyService.REPLAYED_HEADER, "true");
    }
    return response.body(outcome.body());
  }

  @PostMapping("/{id}/reopen")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Membuka kembali periode terbit",
      description = "PUBLISHED menjadi DRAFT. Alasan wajib dan dicatat di audit. Wajib If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<PeriodResponse> reopen(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody ReopenRequest request) {
    return ETags.ok(lifecycle.reopen(id, ETags.expectedVersion(ifMatch), request.reason()));
  }

  @PostMapping("/{id}/archive")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Mengarsipkan periode",
      description = "PUBLISHED menjadi ARCHIVED dan hanya bisa dibaca. Wajib If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<PeriodResponse> archive(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch) {
    return ETags.ok(lifecycle.archive(id, ETags.expectedVersion(ifMatch)));
  }
}
