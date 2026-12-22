package com.aerodemo.roster.api.auth;

import com.aerodemo.roster.api.auth.AuthDtos.LoginRequest;
import com.aerodemo.roster.api.auth.AuthDtos.MeResponse;
import com.aerodemo.roster.api.auth.AuthDtos.RefreshRequest;
import com.aerodemo.roster.api.auth.AuthDtos.TokenResponse;
import com.aerodemo.roster.api.common.docs.ErrorResponses;
import com.aerodemo.roster.api.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@Tag(name = "auth")
class AuthController {

  private final AuthService authService;

  AuthController(AuthService authService) {
    this.authService = authService;
  }

  @PostMapping("/login")
  @PreAuthorize("permitAll()")
  @Operation(
      summary = "Login",
      description =
          "Mengembalikan access token (15 menit) dan refresh token (7 hari). Lima kali gagal"
              + " berturut-turut mengunci akun 15 menit.")
  @ErrorResponses({
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.INVALID_CREDENTIALS,
    ErrorCode.ACCOUNT_LOCKED
  })
  TokenResponse login(@Valid @RequestBody LoginRequest request) {
    return authService.login(request.username(), request.password());
  }

  @PostMapping("/refresh")
  @PreAuthorize("permitAll()")
  @Operation(
      summary = "Memutar refresh token",
      description =
          "Token lama dicabut dan pasangan baru dikembalikan. Memakai ulang token yang sudah"
              + " diputar mencabut semua token aktif pengguna itu.")
  @ErrorResponses({
    ErrorCode.VALIDATION_FAILED,
    ErrorCode.MALFORMED_REQUEST,
    ErrorCode.UNAUTHENTICATED
  })
  TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
    return authService.refresh(request.refreshToken());
  }

  @PostMapping("/logout")
  @PreAuthorize("isAuthenticated()")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Logout", description = "Mencabut refresh token milik pengguna sendiri.")
  @ErrorResponses({ErrorCode.VALIDATION_FAILED, ErrorCode.MALFORMED_REQUEST})
  void logout(@Valid @RequestBody RefreshRequest request) {
    authService.logout(CurrentUser.get(), request.refreshToken());
  }

  @GetMapping("/me")
  @PreAuthorize("isAuthenticated()")
  @Operation(
      summary = "Profil pengguna yang sedang login",
      description = "Id, username, peran, dan crewMemberId (bila CREW) dari token yang dipakai.")
  MeResponse me() {
    return authService.me(CurrentUser.get());
  }
}
