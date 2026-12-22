package com.aerodemo.roster.api.assignment;

import com.aerodemo.roster.api.assignment.AssignmentDtos.AssignmentRequest;
import com.aerodemo.roster.api.assignment.AssignmentDtos.AssignmentResponse;
import com.aerodemo.roster.api.assignment.AssignmentDtos.AssignmentUpdateRequest;
import com.aerodemo.roster.api.assignment.AssignmentDtos.ValidationResult;
import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.idempotency.IdempotencyService;
import com.aerodemo.roster.api.idempotency.IdempotencyService.Outcome;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/assignments")
@Tag(name = "assignments")
class AssignmentController {

  private final AssignmentService service;

  AssignmentController(AssignmentService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Daftar penugasan",
      description =
          "from/to memilih penugasan yang rentangnya beririsan dengan [from, to). Urutan:"
              + " spanStart, position, slotNo.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<AssignmentResponse> list(
      @RequestParam(required = false) UUID periodId,
      @RequestParam(required = false) UUID pairingId,
      @RequestParam(required = false) UUID crewMemberId,
      @RequestParam(required = false) Instant from,
      @RequestParam(required = false) Instant to,
      @ParameterObject @Valid PageQuery page) {
    return service.list(periodId, pairingId, crewMemberId, from, to, page);
  }

  @PostMapping("/validate")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Validasi dry-run penugasan",
      description = "Body sama dengan pembuatan. Tidak menyimpan apa pun; hasil aturan selalu 200.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  ValidationResult validate(@Valid @RequestBody AssignmentRequest request) {
    return service.validate(request);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Membuat penugasan",
      description =
          "Alur PRD 13.5. Pada periode PUBLISHED wajib changeReason. Mendukung Idempotency-Key"
              + " (maksimal 80 karakter); respons yang diputar ulang membawa header"
              + " Idempotent-Replayed: true.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.ASSIGNMENT_REJECTED,
    ErrorCode.IDEMPOTENCY_KEY_REUSED,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<AssignmentResponse> create(
      @Parameter(description = "Kunci idempotensi dari klien")
          @RequestHeader(name = IdempotencyService.HEADER, required = false)
          String idempotencyKey,
      @Valid @RequestBody AssignmentRequest request) {
    Outcome<AssignmentResponse> outcome = service.create(request, idempotencyKey);
    AssignmentResponse body = outcome.body();
    ResponseEntity.BodyBuilder response =
        ResponseEntity.created(URI.create(AssignmentService.PATH + "/" + body.id()))
            .eTag(ETags.of(body.version()));
    if (outcome.replayed()) {
      response.header(IdempotencyService.REPLAYED_HEADER, "true");
    }
    return response.body(body);
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Mengganti kru pada penugasan",
      description = "Validasi sama dengan pembuatan. Pada periode PUBLISHED wajib changeReason.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.ASSIGNMENT_REJECTED,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.DUPLICATE_RESOURCE,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<AssignmentResponse> update(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody AssignmentUpdateRequest request) {
    return ETags.ok(service.update(id, ETags.expectedVersion(ifMatch), request));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Menghapus penugasan",
      description =
          "Pada periode PUBLISHED kirim query changeReason (5 sampai 200 karakter). Penugasan"
              + " yang masih ada di permintaan tukar jadwal terbuka: 409 STATE_TRANSITION_INVALID.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  void delete(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @RequestParam(required = false) String changeReason) {
    service.delete(id, ETags.expectedVersion(ifMatch), changeReason);
  }
}
