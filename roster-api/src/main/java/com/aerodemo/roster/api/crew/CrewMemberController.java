package com.aerodemo.roster.api.crew;

import com.aerodemo.roster.api.auth.CurrentUser;
import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.crew.CrewDtos.CrewMemberRequest;
import com.aerodemo.roster.api.crew.CrewDtos.CrewMemberResponse;
import com.aerodemo.roster.persistence.crew.CrewStatus;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RoleGroup;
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
@RequestMapping("/crew-members")
@Tag(name = "crew")
class CrewMemberController {

  private final CrewMemberService service;

  CrewMemberController(CrewMemberService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER')")
  @Operation(
      summary = "Daftar kru",
      description = "Urutan: employeeNo, fullName, position, hiredOn.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<CrewMemberResponse> list(
      @RequestParam(required = false) CrewStatus status,
      @RequestParam(required = false) RoleGroup roleGroup,
      @RequestParam(required = false) Position position,
      @Parameter(description = "Nama atau nomor pegawai", example = "AD-10")
          @RequestParam(required = false)
          @Size(max = 60)
          String q,
      @ParameterObject @Valid PageQuery page) {
    return service.list(status, roleGroup, position, q, page);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Membuat kru",
      description =
          "Hanya ADMIN. employeeNo unik; posisi harus sesuai kelompok peran (PRD 7.3). 201 dengan ETag.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<CrewMemberResponse> create(@Valid @RequestBody CrewMemberRequest request) {
    CrewMemberResponse created = service.create(request);
    return ResponseEntity.created(URI.create("/api/v1/crew-members/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasAnyRole('ADMIN', 'SCHEDULER', 'CREW')")
  @Operation(summary = "Detail kru", description = "Kru hanya dapat melihat datanya sendiri.")
  @ErrorResponses({ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<CrewMemberResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id, CurrentUser.get()));
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Memperbarui kru",
      description =
          "Wajib If-Match. Status INACTIVE tidak menghapus penugasan; validasi memunculkan"
              + " CREW_INACTIVE untuk kru itu.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.DUPLICATE_RESOURCE,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<CrewMemberResponse> update(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody CrewMemberRequest request) {
    return ETags.ok(service.update(id, ETags.expectedVersion(ifMatch), request));
  }
}
