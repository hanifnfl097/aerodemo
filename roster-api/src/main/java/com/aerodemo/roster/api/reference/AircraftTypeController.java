package com.aerodemo.roster.api.reference;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.reference.ReferenceDtos.AircraftTypeRequest;
import com.aerodemo.roster.api.reference.ReferenceDtos.AircraftTypeResponse;
import com.aerodemo.roster.api.reference.ReferenceDtos.ComplementItem;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/aircraft-types")
@Tag(name = "reference")
class AircraftTypeController {

  private final AircraftTypeService service;

  AircraftTypeController(AircraftTypeService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("isAuthenticated()")
  @Operation(summary = "Daftar tipe pesawat beserta komplemen", description = "Urutan: code, name.")
  @ErrorResponses({ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<AircraftTypeResponse> list(@ParameterObject @Valid PageQuery page) {
    return service.list(page);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Membuat tipe pesawat",
      description = "Komplemen diisi lewat PUT /aircraft-types/{id}/complements.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<AircraftTypeResponse> create(@Valid @RequestBody AircraftTypeRequest request) {
    AircraftTypeResponse created = service.create(request);
    return ResponseEntity.created(URI.create("/api/v1/aircraft-types/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @GetMapping("/{id}")
  @PreAuthorize("isAuthenticated()")
  @Operation(
      summary = "Detail tipe pesawat",
      description = "Beserta komplemen per posisi. Semua peran yang login.")
  @ErrorResponses({ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<AircraftTypeResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Memperbarui tipe pesawat", description = "Wajib If-Match.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.DUPLICATE_RESOURCE,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<AircraftTypeResponse> update(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody AircraftTypeRequest request) {
    return ETags.ok(service.update(id, ETags.expectedVersion(ifMatch), request));
  }

  @PutMapping("/{id}/complements")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Mengganti seluruh komplemen",
      description =
          "Body berupa array `[ { position, requiredCount } ]`, satu entri per posisi. Wajib"
              + " If-Match dengan versi tipe pesawat; versinya naik setelah penggantian.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<AircraftTypeResponse> replaceComplements(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @RequestBody @NotNull List<@Valid @NotNull ComplementItem> items) {
    return ETags.ok(service.replaceComplements(id, ETags.expectedVersion(ifMatch), items));
  }
}
