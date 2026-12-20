package com.aerodemo.roster.api.auth;

import com.aerodemo.roster.persistence.user.UserRole;
import java.util.UUID;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The authenticated caller, read from the verified access token. Used for object-level checks (PRD
 * 14: a crew member asking for another crew member's data gets 404).
 */
public record CurrentUser(UUID id, UserRole role, UUID crewMemberId) {

  public static CurrentUser from(Jwt jwt) {
    String crew = jwt.getClaimAsString(AccessTokens.CLAIM_CREW_MEMBER_ID);
    return new CurrentUser(
        UUID.fromString(jwt.getSubject()),
        UserRole.valueOf(jwt.getClaimAsString(AccessTokens.CLAIM_ROLE)),
        crew == null ? null : UUID.fromString(crew));
  }

  /** Caller of the current request; fails when the request is not authenticated with a JWT. */
  public static CurrentUser get() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
      return from(jwt);
    }
    throw new AuthenticationCredentialsNotFoundException("No authenticated user");
  }

  public boolean isCrew() {
    return role == UserRole.CREW;
  }

  /** True when this caller may see data of {@code crewMemberId}: staff always, crew only own. */
  public boolean canSeeCrew(UUID crewMemberId) {
    return !isCrew() || crewMemberId.equals(this.crewMemberId);
  }
}
