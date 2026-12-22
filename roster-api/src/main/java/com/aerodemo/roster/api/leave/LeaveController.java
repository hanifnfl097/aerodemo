package com.aerodemo.roster.api.leave;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.leave.LeaveDtos.ApproveRequest;
import com.aerodemo.roster.api.leave.LeaveDtos.LeaveCreateRequest;
import com.aerodemo.roster.api.leave.LeaveDtos.LeaveResponse;
import com.aerodemo.roster.api.leave.LeaveDtos.RejectRequest;
import com.aerodemo.roster.persistence.request.LeaveStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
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

/** PRD 13.8. */
@RestController
@RequestMapping("/leave-requests")
@Tag(name = "leave")
class LeaveController {

  private final LeaveService service;

  LeaveController(LeaveService service) {
    this.service = service;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Mengajukan cuti",
      description =
          "Untuk diri sendiri. type ANNUAL_LEAVE, TRAINING, atau OTHER (SICK tidak diajukan)."
              + " Tanggal mulai tidak boleh lampau; rentang tidak boleh beririsan dengan absensi"
              + " atau pengajuan PENDING lain. 201 beserta conflicts[]: penugasan pada rentang itu.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<LeaveResponse> create(@Valid @RequestBody LeaveCreateRequest request) {
    LeaveResponse body = service.create(request);
    return ResponseEntity.created(URI.create("/api/v1/leave-requests/" + body.id()))
        .eTag(ETags.of(body.version()))
        .body(body);
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('SCHEDULER', 'CREW')")
  @Operation(
      summary = "Daftar pengajuan cuti",
      description =
          "Kru hanya melihat miliknya; crewMemberId hanya untuk scheduler. from/to memilih"
              + " pengajuan yang beririsan dengan [from, to] (inklusif). Terbaru dulu.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<LeaveResponse> list(
      @RequestParam(required = false) LeaveStatus status,
      @RequestParam(required = false) UUID crewMemberId,
      @RequestParam(required = false) LocalDate from,
      @RequestParam(required = false) LocalDate to,
      @ParameterObject @Valid PageQuery page) {
    return service.list(status, crewMemberId, from, to, page);
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('SCHEDULER', 'CREW')")
  @Operation(
      summary = "Detail pengajuan cuti",
      description = "Pengajuan PENDING disertai conflicts[] terkini. Milik kru lain: 404.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<LeaveResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id));
  }

  @PostMapping("/{id}/approve")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Menyetujui cuti",
      description =
          "Wajib If-Match. Masih ada penugasan pada rentang itu: 422"
              + " LEAVE_CONFLICTS_WITH_ASSIGNMENTS beserta violations. Efek: absensi dibuat,"
              + " notifikasi LEAVE_DECIDED, audit.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.LEAVE_CONFLICTS_WITH_ASSIGNMENTS,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<LeaveResponse> approve(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody(required = false) ApproveRequest request) {
    return ETags.ok(service.approve(id, ETags.expectedVersion(ifMatch), request));
  }

  @PostMapping("/{id}/reject")
  @PreAuthorize("hasRole('SCHEDULER')")
  @Operation(
      summary = "Menolak cuti",
      description = "Wajib If-Match dan note. Efek: notifikasi LEAVE_DECIDED, audit.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.STATE_TRANSITION_INVALID,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<LeaveResponse> reject(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody RejectRequest request) {
    return ETags.ok(service.reject(id, ETags.expectedVersion(ifMatch), request));
  }

  @PostMapping("/{id}/cancel")
  @PreAuthorize("hasRole('CREW')")
  @Operation(
      summary = "Membatalkan pengajuan cuti",
      description = "Oleh kru pemohon, hanya saat PENDING. Milik kru lain: 404.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.STATE_TRANSITION_INVALID
  })
  ResponseEntity<LeaveResponse> cancel(@PathVariable UUID id) {
    return ETags.ok(service.cancel(id));
  }
}
