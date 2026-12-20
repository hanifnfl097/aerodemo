package com.aerodemo.roster.api.auth;

import com.aerodemo.roster.persistence.user.UserRole;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request and response bodies of the {@code auth} endpoints (PRD 13.1). */
public final class AuthDtos {

  private AuthDtos() {}

  public record LoginRequest(
      @Schema(example = "scheduler1") @NotBlank @Size(max = 60) String username,
      @Schema(example = "rahasia-demo-123") @NotBlank @Size(max = 128) String password) {}

  public record RefreshRequest(
      @Schema(example = "q3Zt9yWm0bE2wQK6v6l3J0z5mJ8sP1hR4aT7uC9dXfA") @NotBlank @Size(max = 100)
          String refreshToken) {}

  /** Profile of the logged-in user, also returned by GET /auth/me. */
  public record MeResponse(
      UUID id,
      @Schema(example = "ad-1003") String username,
      @Schema(example = "CREW") UserRole role,
      @Schema(nullable = true) UUID crewMemberId) {}

  public record TokenResponse(
      @Schema(example = "eyJhbGciOiJIUzI1NiJ9...") String accessToken,
      @Schema(example = "q3Zt9yWm0bE2wQK6v6l3J0z5mJ8sP1hR4aT7uC9dXfA") String refreshToken,
      @Schema(example = "900") long expiresInSeconds,
      MeResponse user) {}
}
