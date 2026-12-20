package com.aerodemo.roster.persistence.user;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Login account (PRD 7.2), mapped to table {@code users}. The password hash never leaves the
 * persistence and auth layers.
 */
@Entity
@Table(name = "users")
public class UserAccount extends VersionedEntity {

  @Column(name = "username", nullable = false, length = 60)
  private String username;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(name = "role", nullable = false, length = 10)
  private UserRole role;

  @Column(name = "crew_member_id")
  private UUID crewMemberId;

  @Column(name = "enabled", nullable = false)
  private boolean enabled;

  // Maintained only through UserAccountRepository's atomic update queries.
  @Column(name = "failed_login_count", nullable = false, insertable = false, updatable = false)
  private int failedLoginCount;

  @Column(name = "locked_until", insertable = false, updatable = false)
  private Instant lockedUntil;

  protected UserAccount() {}

  public UserAccount(String username, String passwordHash, UserRole role, UUID crewMemberId) {
    this.username = username;
    this.passwordHash = passwordHash;
    this.role = role;
    this.crewMemberId = crewMemberId;
    this.enabled = true;
  }

  public void changeRole(UserRole role, UUID crewMemberId) {
    this.role = role;
    this.crewMemberId = crewMemberId;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public void changePasswordHash(String passwordHash) {
    this.passwordHash = passwordHash;
  }

  public String getUsername() {
    return username;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public UserRole getRole() {
    return role;
  }

  public UUID getCrewMemberId() {
    return crewMemberId;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public int getFailedLoginCount() {
    return failedLoginCount;
  }

  public Instant getLockedUntil() {
    return lockedUntil;
  }

  /** True while a lockout set by repeated failed logins is still running at {@code now}. */
  public boolean isLockedAt(Instant now) {
    return lockedUntil != null && lockedUntil.isAfter(now);
  }
}
