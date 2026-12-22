package com.aerodemo.roster.persistence.user;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

  /**
   * Locks the row so two concurrent refreshes with the same token are serialised: the second one
   * sees the token already rotated and is treated as reuse.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from RefreshToken t where t.tokenHash = :tokenHash")
  Optional<RefreshToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

  Optional<RefreshToken> findByTokenHash(String tokenHash);

  /** Revokes every still-active token of a user (reuse detection, PRD 14). */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update RefreshToken t set t.revokedAt = :at where t.userId = :userId and t.revokedAt is null")
  int revokeAllActive(@Param("userId") UUID userId, @Param("at") Instant at);

  /**
   * First step of the refresh-token-cleanup job (PRD 18.3): rows that point at a token about to be
   * deleted lose that link, since {@code replaced_by_id} is ON DELETE RESTRICT.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
          update refresh_tokens set replaced_by_id = null
          where replaced_by_id in (select id from refresh_tokens
                                   where expires_at < :before or revoked_at < :before)
          """,
      nativeQuery = true)
  int unlinkReplacementsOfStale(@Param("before") Instant before);

  /** Deletes tokens that expired, or were revoked, before {@code before}. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value = "delete from refresh_tokens where expires_at < :before or revoked_at < :before",
      nativeQuery = true)
  int deleteStale(@Param("before") Instant before);
}
