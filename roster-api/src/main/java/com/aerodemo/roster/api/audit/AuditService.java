package com.aerodemo.roster.api.audit;

import com.aerodemo.roster.api.common.web.RequestIdFilter;
import com.aerodemo.roster.persistence.audit.AuditEventStore;
import com.aerodemo.roster.persistence.audit.AuditEventStore.NewAuditEvent;
import com.aerodemo.roster.persistence.user.UserAccount;
import com.aerodemo.roster.persistence.user.UserAccountRepository;
import com.aerodemo.roster.persistence.user.UserRole;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes one audit row inside the caller's business transaction (PRD 15.2), so the change and its
 * trace commit or roll back together. {@code before} and {@code after} are response DTOs, which
 * never hold secrets; null means "absent".
 */
@Service
public class AuditService {

  /** {@code audit_events.request_id} is 40 characters; client ids may be up to 64. */
  private static final int REQUEST_ID_LENGTH = 40;

  private final AuditEventStore store;
  private final UserAccountRepository users;
  private final JsonMapper jsonMapper;
  private final Clock clock;

  public AuditService(
      AuditEventStore store, UserAccountRepository users, JsonMapper jsonMapper, Clock clock) {
    this.store = store;
    this.users = users;
    this.jsonMapper = jsonMapper;
    this.clock = clock;
  }

  /**
   * Records an action of the authenticated caller, copying the username and the role the caller has
   * now (ADR 0002 butir 89): a later role change must not rewrite who acted under which role.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public UUID record(
      AuditAction action, UUID entityId, UUID periodId, Object before, Object after) {
    UUID actorId = currentUserId();
    UserAccount actor = actorId == null ? null : users.findById(actorId).orElse(null);
    return recordAs(
        actorId,
        actor == null ? null : actor.getUsername(),
        actor == null ? null : actor.getRole(),
        action,
        entityId,
        periodId,
        before,
        after);
  }

  /**
   * Records an action whose actor is not the authenticated caller, e.g. a login attempt. {@code
   * actorRole} is null for system actors.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public UUID recordAs(
      UUID actorId,
      String actorUsername,
      UserRole actorRole,
      AuditAction action,
      UUID entityId,
      UUID periodId,
      Object before,
      Object after) {
    return store.insert(
        new NewAuditEvent(
            clock.instant(),
            actorId,
            actorUsername,
            actorRole == null ? null : actorRole.name(),
            action.name(),
            action.entityType().name(),
            entityId,
            periodId,
            json(before),
            json(after),
            requestId()));
  }

  private String json(Object value) {
    return value == null ? null : jsonMapper.writeValueAsString(value);
  }

  /** The JWT subject is the user id (AccessTokens); read here to keep audit free of auth. */
  private static UUID currentUserId() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || !authentication.isAuthenticated()) {
      return null;
    }
    try {
      return UUID.fromString(authentication.getName());
    } catch (IllegalArgumentException notAUserId) {
      return null;
    }
  }

  private static String requestId() {
    String id = MDC.get(RequestIdFilter.MDC_KEY);
    return id == null || id.length() <= REQUEST_ID_LENGTH ? id : id.substring(0, REQUEST_ID_LENGTH);
  }
}
