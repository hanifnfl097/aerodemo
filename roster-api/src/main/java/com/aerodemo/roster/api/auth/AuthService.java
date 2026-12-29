package com.aerodemo.roster.api.auth;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.auth.AuthDtos.MeResponse;
import com.aerodemo.roster.api.auth.AuthDtos.TokenResponse;
import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ErrorCode;
import com.aerodemo.roster.persistence.user.RefreshToken;
import com.aerodemo.roster.persistence.user.RefreshTokenRepository;
import com.aerodemo.roster.persistence.user.UserAccount;
import com.aerodemo.roster.persistence.user.UserAccountRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login, refresh token rotation, logout and profile (PRD 14). Failed attempts and their audit rows
 * are committed even though the request fails, hence {@code noRollbackFor}. A failed login with an
 * unknown username is only logged: it has no user to point at (ADR 0002).
 */
@Service
public class AuthService {

  private static final Logger log = LoggerFactory.getLogger(AuthService.class);

  private final UserAccountRepository users;
  private final RefreshTokenRepository refreshTokens;
  private final PasswordEncoder passwordEncoder;
  private final AccessTokens accessTokens;
  private final RosterProperties properties;
  private final AuditService audit;
  private final Clock clock;

  /** Compared against for unknown usernames so both failure paths cost one bcrypt check. */
  private final String dummyHash;

  public AuthService(
      UserAccountRepository users,
      RefreshTokenRepository refreshTokens,
      PasswordEncoder passwordEncoder,
      AccessTokens accessTokens,
      RosterProperties properties,
      AuditService audit,
      Clock clock) {
    this.users = users;
    this.refreshTokens = refreshTokens;
    this.passwordEncoder = passwordEncoder;
    this.accessTokens = accessTokens;
    this.properties = properties;
    this.audit = audit;
    this.clock = clock;
    this.dummyHash = passwordEncoder.encode("timing-equaliser-not-a-real-password");
  }

  @Transactional(noRollbackFor = ApiException.class)
  public TokenResponse login(String username, String password) {
    Instant now = clock.instant();
    String normalized = username.trim().toLowerCase(Locale.ROOT);
    Optional<UserAccount> found = users.findByUsername(normalized);
    if (found.isEmpty()) {
      passwordEncoder.matches(password, dummyHash);
      log.info("LOGIN_FAILED reason=unknown-user");
      throw ApiException.of(ErrorCode.INVALID_CREDENTIALS);
    }
    UserAccount user = found.get();
    if (user.isLockedAt(now)) {
      log.warn("LOGIN_FAILED reason=locked username={}", user.getUsername());
      auditFailedLogin(user, "LOCKED");
      throw ApiException.of(ErrorCode.ACCOUNT_LOCKED);
    }
    boolean passwordMatches = passwordEncoder.matches(password, user.getPasswordHash());
    if (!passwordMatches) {
      RosterProperties.Login login = properties.security().login();
      users.registerFailedLogin(
          user.getId(), login.maxFailedAttempts(), now.plus(login.lockoutDuration()));
      log.info("LOGIN_FAILED reason=bad-password username={}", user.getUsername());
      auditFailedLogin(user, "BAD_PASSWORD");
      throw ApiException.of(ErrorCode.INVALID_CREDENTIALS);
    }
    if (!user.isEnabled()) {
      log.info("LOGIN_FAILED reason=disabled username={}", user.getUsername());
      auditFailedLogin(user, "DISABLED");
      throw ApiException.of(ErrorCode.INVALID_CREDENTIALS);
    }
    users.registerSuccessfulLogin(user.getId());
    log.info("LOGIN_SUCCEEDED username={}", user.getUsername());
    audit.recordAs(
        user.getId(),
        user.getUsername(),
        user.getRole(),
        AuditAction.LOGIN_SUCCEEDED,
        user.getId(),
        null,
        null,
        null);
    return issueTokens(user, now);
  }

  /**
   * The attempt is not the account owner's act, so there is no actor id; the attempted username and
   * that account's role are copied (ADR 0002 butir 89).
   */
  private void auditFailedLogin(UserAccount user, String reason) {
    audit.recordAs(
        null,
        user.getUsername(),
        user.getRole(),
        AuditAction.LOGIN_FAILED,
        user.getId(),
        null,
        null,
        Map.of("reason", reason));
  }

  /**
   * Rotates a refresh token. Presenting a token that was already rotated means it leaked or was
   * replayed: every active token of that user is revoked (PRD 14).
   */
  @Transactional(noRollbackFor = ApiException.class)
  public TokenResponse refresh(String rawToken) {
    Instant now = clock.instant();
    RefreshToken current =
        refreshTokens
            .findByTokenHashForUpdate(RefreshTokenCodec.hash(rawToken))
            .orElseThrow(AuthService::unauthenticated);
    if (current.isRevoked()) {
      if (current.getReplacedById() != null) {
        int revoked = refreshTokens.revokeAllActive(current.getUserId(), now);
        log.warn("REFRESH_TOKEN_REUSED userId={} revokedTokens={}", current.getUserId(), revoked);
        audit.recordAs(
            null,
            null,
            null,
            AuditAction.REFRESH_TOKEN_REUSED,
            current.getUserId(),
            null,
            null,
            Map.of("revokedTokens", revoked));
      }
      throw unauthenticated();
    }
    if (current.isExpiredAt(now)) {
      throw unauthenticated();
    }
    UserAccount user =
        users
            .findById(current.getUserId())
            .filter(UserAccount::isEnabled)
            .orElseThrow(AuthService::unauthenticated);

    String raw = RefreshTokenCodec.generate();
    RefreshToken next = refreshTokens.save(newRefreshToken(user, raw, now));
    current.revoke(now, next.getId());
    return new TokenResponse(accessTokens.issue(user), raw, accessTokens.ttlSeconds(), me(user));
  }

  /** Revokes the token only when it belongs to the caller; anything else is ignored silently. */
  @Transactional
  public void logout(CurrentUser caller, String rawToken) {
    refreshTokens
        .findByTokenHashForUpdate(RefreshTokenCodec.hash(rawToken))
        .filter(token -> token.getUserId().equals(caller.id()))
        .filter(token -> !token.isRevoked())
        .ifPresent(token -> token.revoke(clock.instant(), null));
  }

  @Transactional(readOnly = true)
  public MeResponse me(CurrentUser caller) {
    return users
        .findById(caller.id())
        .map(AuthService::me)
        .orElseThrow(AuthService::unauthenticated);
  }

  private TokenResponse issueTokens(UserAccount user, Instant now) {
    String raw = RefreshTokenCodec.generate();
    refreshTokens.save(newRefreshToken(user, raw, now));
    return new TokenResponse(accessTokens.issue(user), raw, accessTokens.ttlSeconds(), me(user));
  }

  private RefreshToken newRefreshToken(UserAccount user, String raw, Instant now) {
    return new RefreshToken(
        user.getId(),
        RefreshTokenCodec.hash(raw),
        now.plus(properties.security().jwt().refreshTokenTtl()));
  }

  static MeResponse me(UserAccount user) {
    return new MeResponse(user.getId(), user.getUsername(), user.getRole(), user.getCrewMemberId());
  }

  private static ApiException unauthenticated() {
    return ApiException.of(ErrorCode.UNAUTHENTICATED);
  }
}
