package com.aerodemo.roster.api.flight;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.flight.FlightDtos.FlightRequest;
import com.aerodemo.roster.api.flight.FlightDtos.FlightResponse;
import com.aerodemo.roster.api.flight.FlightDtos.FlightUpdateRequest;
import com.aerodemo.roster.persistence.roster.FlightStatus;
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
@RequestMapping("/flights")
@Tag(name = "flights")
class FlightController {

  private final FlightService service;

  FlightController(FlightService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Daftar penerbangan",
      description =
          "from/to menyaring jam berangkat, [from, to). unassigned=true: belum masuk pairing."
              + " Urutan: schedDeparture, flightNo.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<FlightResponse> list(
      @RequestParam(required = false) UUID periodId,
      @RequestParam(required = false) Instant from,
      @RequestParam(required = false) Instant to,
      @RequestParam(required = false) FlightStatus status,
      @Parameter(description = "true: belum masuk pairing; false: sudah")
          @RequestParam(required = false)
          Boolean unassigned,
      @ParameterObject @Valid PageQuery page) {
    return service.list(periodId, from, to, status, unassigned, page);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Membuat penerbangan",
      description =
          "Hanya pada periode DRAFT. Berangkat dan tiba jatuh pada tanggal periode menurut"
              + " roster.calendar-zone.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<FlightResponse> create(@Valid @RequestBody FlightRequest request) {
    FlightResponse created = service.create(request);
    return ResponseEntity.created(URI.create("/api/v1/flights/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Detail penerbangan",
      description = "ADMIN dan SCHEDULER. Waktu dalam UTC; ETag untuk perubahan berikutnya.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<FlightResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Mengubah penerbangan",
      description =
          "Hanya pada periode DRAFT. Bila penerbangan sudah masuk pairing, rentang pairing dan"
              + " penugasannya dihitung ulang lalu aturan divalidasi ulang dalam transaksi yang"
              + " sama; pelanggaran dibalas PAIRING_INVALID.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PAIRING_INVALID,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.DUPLICATE_RESOURCE,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<FlightResponse> update(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody FlightUpdateRequest request) {
    return ETags.ok(service.update(id, ETags.expectedVersion(ifMatch), request));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(summary = "Menghapus penerbangan", description = "Hanya bila belum masuk pairing.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.PERIOD_NOT_EDITABLE,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  void delete(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch) {
    service.delete(id, ETags.expectedVersion(ifMatch));
  }
}
