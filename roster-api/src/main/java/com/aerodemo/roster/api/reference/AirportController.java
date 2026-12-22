package com.aerodemo.roster.api.reference;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.reference.ReferenceDtos.AirportRequest;
import com.aerodemo.roster.api.reference.ReferenceDtos.AirportResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
@RequestMapping("/airports")
@Tag(name = "reference")
class AirportController {

  private final AirportService service;

  AirportController(AirportService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("isAuthenticated()")
  @Operation(summary = "Daftar bandara", description = "Urutan: iataCode, name, city.")
  @ErrorResponses({ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<AirportResponse> list(
      @Parameter(description = "Cari di kode IATA/ICAO, nama, atau kota", example = "jakarta")
          @RequestParam(required = false)
          @Size(max = 60)
          String q,
      @ParameterObject @Valid PageQuery page) {
    return service.list(q, page);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Membuat bandara",
      description = "Hanya ADMIN. Kode IATA tiga huruf besar dan unik; timezone nama zona IANA.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<AirportResponse> create(@Valid @RequestBody AirportRequest request) {
    AirportResponse created = service.create(request);
    return ResponseEntity.created(URI.create("/api/v1/airports/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @GetMapping("/{id}")
  @PreAuthorize("isAuthenticated()")
  @Operation(summary = "Detail bandara", description = "Semua peran yang login.")
  @ErrorResponses({ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<AirportResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Memperbarui bandara", description = "Wajib If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.DUPLICATE_RESOURCE,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<AirportResponse> update(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody AirportRequest request) {
    return ETags.ok(service.update(id, ETags.expectedVersion(ifMatch), request));
  }
}
