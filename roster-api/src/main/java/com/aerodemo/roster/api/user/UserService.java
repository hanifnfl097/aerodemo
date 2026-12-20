package com.aerodemo.roster.api.user;

import com.aerodemo.roster.api.audit.AuditAction;
import com.aerodemo.roster.api.audit.AuditService;
import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.paging.PageQuery;
import com.aerodemo.roster.api.common.paging.PageResponse;
import com.aerodemo.roster.api.common.web.ETags;
import com.aerodemo.roster.api.user.UserDtos.CreateUserRequest;
import com.aerodemo.roster.api.user.UserDtos.UpdateUserRequest;
import com.aerodemo.roster.api.user.UserDtos.UserResponse;
import com.aerodemo.roster.persistence.crew.CrewMemberRepository;
import com.aerodemo.roster.persistence.user.RefreshTokenRepository;
import com.aerodemo.roster.persistence.user.UserAccount;
import com.aerodemo.roster.persistence.user.UserAccountRepository;
import com.aerodemo.roster.persistence.user.UserRole;
import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

  private static final Logger log = LoggerFactory.getLogger(UserService.class);

  static final Map<String, String> SORTS =
      Map.of("username", "username", "role", "role", "createdAt", "createdAt");

  private final UserAccountRepository users;
  private final CrewMemberRepository crewMembers;
  private final RefreshTokenRepository refreshTokens;
  private final PasswordEncoder passwordEncoder;
  private final UserMapper mapper;
  private final AuditService audit;
  private final Clock clock;

  public UserService(
      UserAccountRepository users,
      CrewMemberRepository crewMembers,
      RefreshTokenRepository refreshTokens,
      PasswordEncoder passwordEncoder,
      UserMapper mapper,
      AuditService audit,
      Clock clock) {
    this.users = users;
    this.crewMembers = crewMembers;
    this.refreshTokens = refreshTokens;
    this.passwordEncoder = passwordEncoder;
    this.mapper = mapper;
    this.audit = audit;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public PageResponse<UserResponse> list(UserRole role, Boolean enabled, PageQuery page) {
    Specification<UserAccount> spec = Specification.unrestricted();
    if (role != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("role"), role));
    }
    if (enabled != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("enabled"), enabled));
    }
    return PageResponse.of(
        users.findAll(spec, page.toPageable(SORTS, Sort.by("username"))), mapper::toResponse);
  }

  @Transactional(readOnly = true)
  public UserResponse get(UUID id) {
    return mapper.toResponse(find(id));
  }

  @Transactional
  public UserResponse create(CreateUserRequest request) {
    String username = request.username().toLowerCase(Locale.ROOT);
    if (users.findByUsername(username).isPresent()) {
      throw ApiException.duplicate();
    }
    checkCrewLink(request.role(), request.crewMemberId(), null);
    UserAccount user =
        new UserAccount(
            username,
            passwordEncoder.encode(request.password()),
            request.role(),
            request.crewMemberId());
    UserAccount saved = users.saveAndFlush(user);
    UserResponse response = mapper.toResponse(saved);
    audit.record(AuditAction.USER_CREATED, saved.getId(), null, null, response);
    log.info("USER_CREATED userId={} role={}", saved.getId(), saved.getRole());
    return response;
  }

  @Transactional
  public UserResponse update(UUID id, long expectedVersion, UpdateUserRequest request) {
    if (request.role() == null
        && request.enabled() == null
        && request.password() == null
        && request.crewMemberId() == null) {
      throw ApiException.invalid("request", "emptyPatch");
    }
    UserAccount user = find(id);
    ETags.check(expectedVersion, user.getVersion());
    UserResponse before = mapper.toResponse(user);

    UserRole role = Objects.requireNonNullElse(request.role(), user.getRole());
    UUID crewMemberId;
    if (role == UserRole.CREW) {
      crewMemberId = Objects.requireNonNullElse(request.crewMemberId(), user.getCrewMemberId());
    } else if (request.crewMemberId() != null) {
      throw ApiException.invalid("crewMemberId", "crewMemberForbiddenForRole");
    } else {
      crewMemberId = null;
    }
    checkCrewLink(role, crewMemberId, user.getId());
    user.changeRole(role, crewMemberId);

    boolean revokeSessions = false;
    if (request.enabled() != null) {
      revokeSessions = user.isEnabled() && !request.enabled();
      user.setEnabled(request.enabled());
    }
    if (request.password() != null) {
      user.changePasswordHash(passwordEncoder.encode(request.password()));
      revokeSessions = true;
    }
    UserAccount saved = users.saveAndFlush(user);
    if (revokeSessions) {
      refreshTokens.revokeAllActive(saved.getId(), clock.instant());
    }
    UserResponse response = mapper.toResponse(saved);
    audit.record(AuditAction.USER_UPDATED, saved.getId(), null, before, response);
    log.info("USER_UPDATED userId={} role={}", saved.getId(), saved.getRole());
    return response;
  }

  /** PRD 7.2: CREW accounts link to exactly one existing crew member; other roles link to none. */
  private void checkCrewLink(UserRole role, UUID crewMemberId, UUID userId) {
    if (role != UserRole.CREW) {
      if (crewMemberId != null) {
        throw ApiException.invalid("crewMemberId", "crewMemberForbiddenForRole");
      }
      return;
    }
    if (crewMemberId == null) {
      throw ApiException.invalid("crewMemberId", "crewMemberRequiredForCrewRole");
    }
    if (!crewMembers.existsById(crewMemberId)) {
      throw ApiException.invalid("crewMemberId", "crewMemberNotFound");
    }
    users
        .findByCrewMemberId(crewMemberId)
        .filter(other -> !other.getId().equals(userId))
        .ifPresent(
            other -> {
              throw ApiException.invalid("crewMemberId", "crewMemberAlreadyLinked");
            });
  }

  private UserAccount find(UUID id) {
    return users.findById(id).orElseThrow(ApiException::notFound);
  }
}
