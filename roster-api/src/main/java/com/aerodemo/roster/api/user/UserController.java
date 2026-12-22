package com.aerodemo.roster.api.user;

import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.user.UserDtos.CreateUserRequest;
import com.aerodemo.roster.api.user.UserDtos.UpdateUserRequest;
import com.aerodemo.roster.api.user.UserDtos.UserResponse;
import com.aerodemo.roster.persistence.user.UserRole;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users")
@Tag(name = "users")
class UserController {

  private final UserService service;

  UserController(UserService service) {
    this.service = service;
  }

  @GetMapping
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Daftar pengguna", description = "Urutan: username, role, createdAt.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  PageResponse<UserResponse> list(
      @RequestParam(required = false) UserRole role,
      @RequestParam(required = false) Boolean enabled,
      @ParameterObject @Valid PageQuery page) {
    return service.list(role, enabled, page);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Membuat pengguna", description = "Kata sandi minimal 10 karakter.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.DUPLICATE_RESOURCE
  })
  ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
    UserResponse created = service.create(request);
    return ResponseEntity.created(URI.create("/api/v1/users/" + created.id()))
        .eTag(ETags.of(created.version()))
        .body(created);
  }

  @GetMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Detail pengguna",
      description = "Hanya ADMIN. Hash kata sandi tidak pernah dikembalikan.")
  @ErrorResponses({ErrorCode.FORBIDDEN, ErrorCode.NOT_FOUND, ErrorCode.MALFORMED_REQUEST})
  ResponseEntity<UserResponse> get(@PathVariable UUID id) {
    return ETags.ok(service.get(id));
  }

  @PatchMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Mengubah pengguna",
      description =
          "Mengubah role, enabled, password, crewMemberId. Mengganti kata sandi atau menonaktifkan"
              + " akun mencabut semua refresh token pengguna itu.")
  @ErrorResponses({
    ErrorCode.FORBIDDEN,
    ErrorCode.NOT_FOUND,
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.VERSION_CONFLICT,
    ErrorCode.DUPLICATE_RESOURCE,
    ErrorCode.PRECONDITION_REQUIRED
  })
  ResponseEntity<UserResponse> update(
      @PathVariable UUID id,
      @RequestHeader(name = ETags.IF_MATCH, required = false) String ifMatch,
      @Valid @RequestBody UpdateUserRequest request) {
    return ETags.ok(service.update(id, ETags.expectedVersion(ifMatch), request));
  }
}
