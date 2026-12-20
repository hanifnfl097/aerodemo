package com.aerodemo.roster.api.user;

import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.persistence.user.UserRole;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** Bodies of the {@code users} endpoints (PRD 13.1). The password hash is never part of them. */
public final class UserDtos {

  /** Lower-case letters, digits, dot, underscore and hyphen, e.g. {@code ad-1031}. */
  static final String USERNAME_PATTERN = "^[A-Za-z0-9._-]{3,60}$";

  private UserDtos() {}

  public record UserResponse(
      UUID id,
      @Schema(example = "scheduler3") String username,
      @Schema(example = "SCHEDULER") UserRole role,
      @Schema(nullable = true) UUID crewMemberId,
      @Schema(example = "true") boolean enabled,
      @Schema(nullable = true, description = "Terisi selama akun terkunci karena gagal login")
          Instant lockedUntil,
      @Schema(example = "0") long version)
      implements ETags.Versioned {}

  public record CreateUserRequest(
      @Schema(example = "scheduler3", description = "Disimpan dalam huruf kecil")
          @NotBlank
          @Pattern(regexp = USERNAME_PATTERN)
          String username,
      @Schema(example = "kata-sandi-panjang") @NotBlank @Size(min = 10, max = 128) String password,
      @Schema(example = "SCHEDULER") @NotNull UserRole role,
      @Schema(nullable = true, description = "Wajib untuk CREW, harus kosong untuk peran lain")
          UUID crewMemberId) {}

  /**
   * Partial update; absent fields stay unchanged. When the role becomes non-CREW the crew link is
   * removed; when it stays or becomes CREW without {@code crewMemberId}, the current link is kept.
   */
  public record UpdateUserRequest(
      @Schema(nullable = true, example = "ADMIN") UserRole role,
      @Schema(nullable = true, example = "false") Boolean enabled,
      @Schema(nullable = true) @Size(min = 10, max = 128) String password,
      @Schema(nullable = true) UUID crewMemberId) {}
}
