package com.aerodemo.roster.api.swap;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.idempotency.IdempotencyService;
import com.aerodemo.roster.api.idempotency.IdempotencyService.Outcome;
import com.aerodemo.roster.api.swap.SwapDtos.ApproveRequest;
import com.aerodemo.roster.api.swap.SwapDtos.RejectRequest;
import com.aerodemo.roster.api.swap.SwapDtos.SwapCreateRequest;
import com.aerodemo.roster.api.swap.SwapDtos.SwapResponse;
import com.aerodemo.roster.persistence.request.SwapStatus;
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

/** PRD 13.9. */
@RestController
@RequestMapping("/swap-requests")
@Tag(name = "swaps")
class SwapController {

  private final SwapService service;

  SwapController(SwapService service) {
    this.service = service;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Mengajukan tukar jadwal",
      description =
          "Pemohon pemilik requesterAssignmentId; target aktif, berposisi sama, bukan pemohon;"
              + " counterAssignmentId (opsional) milik target. Periode harus PUBLISHED dan"
              + " keberangkatan pertama paling cepat roster.swap.min-notice (48 jam) lagi."
              + " Dry-run engine sesudah tukar; ERROR menjadi 422 SWAP_ILLEGAL. Satu penugasan hanya"
              + " punya satu permintaan terbuka (409 DUPLICATE_RESOURCE). Mendukung Idempotency-Key.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.SWAP_ILLEGAL,
    ErrorCode.DUPLICATE_RESOURCE,
    ErrorCode.IDEMPOTENCY_KEY_REUSED
  })
  ResponseEntity<SwapResponse> create(
      @Parameter(description = "Kunci idempotensi dari klien")
          @RequestHeader(name = IdempotencyService.HEADER, required = false)
          String idempotencyKey,
      @Valid @RequestBody SwapCreateRequest request) {
    Outcome<SwapResponse> outcome = service.create(request, idempotencyKey);
    SwapResponse body = outcome.body();
    ResponseEntity.BodyBuilder response =
        ResponseEntity.created(URI.create(SwapService.PATH + "/" + body.id()))
            .eTag(ETags.of(body.version()));
    if (outcome.replayed()) {
      response.header(IdempotencyService.REPLAYED_HEADER, "true");
    }
    return response.body(body);
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('SCHEDULER', 'CREW')")
  @Operation(
      summary = "Daftar tukar jadwal",
      description = "Kru melihat yang melibatkan dirinya; scheduler melihat semua. Terbaru dulu.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<SwapResponse> list(
      @RequestParam(required = false) SwapStatus status, @ParameterObject @Valid PageQuery page) {
    return service.list(status, page);
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('SCHEDULER', 'CREW')")
  @Operation(
      summary = "Detail tukar jadwal",
      description = "Beserta validationSnapshot. Kru yang bukan pihak terkait: 404.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<SwapResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id));
  }

  @PostMapping("/{id}/accept")
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Target menerima tukar jadwal",
      description =
          "PENDING_PEER menjadi PENDING_SCHEDULER; semua scheduler mendapat notifikasi. Wajib"
              + " If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<SwapResponse> accept(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch) {
    return ETags.ok(service.accept(id, ETags.expectedVersion(ifMatch)));
  }

  @PostMapping("/{id}/decline")
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Target menolak tukar jadwal",
      description = "PENDING_PEER menjadi REJECTED. Wajib If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<SwapResponse> decline(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch) {
    return ETags.ok(service.decline(id, ETags.expectedVersion(ifMatch)));
  }

  @PostMapping("/{id}/cancel")
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Pemohon membatalkan tukar jadwal",
      description = "Dari PENDING_PEER atau PENDING_SCHEDULER menjadi CANCELLED. Wajib If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<SwapResponse> cancel(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch) {
    return ETags.ok(service.cancel(id, ETags.expectedVersion(ifMatch)));
  }

  @PostMapping("/{id}/approve")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Scheduler menyetujui tukar jadwal",
      description =
          "Hanya dari PENDING_SCHEDULER. Validasi ulang pada data terkini; ERROR menjadi 422"
              + " SWAP_ILLEGAL dan status tetap. Bila lolos, kru pada penugasan ditukar"
              + " (source SWAP) dalam satu transaksi, notifikasi SWAP_DECIDED ke kedua kru. Wajib"
              + " If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.SWAP_ILLEGAL,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<SwapResponse> approve(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody(required = false) ApproveRequest request) {
    return ETags.ok(service.approve(id, ETags.expectedVersion(ifMatch), request));
  }

  @PostMapping("/{id}/reject")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Scheduler menolak tukar jadwal",
      description = "Hanya dari PENDING_SCHEDULER. Wajib If-Match dan note.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<SwapResponse> reject(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody RejectRequest request) {
    return ETags.ok(service.reject(id, ETags.expectedVersion(ifMatch), request));
  }
}
