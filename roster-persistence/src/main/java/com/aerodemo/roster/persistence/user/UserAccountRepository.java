package com.aerodemo.roster.persistence.user;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAccountRepository
    extends JpaRepository<UserAccount, UUID>, JpaSpecificationExecutor<UserAccount> {

  Optional<UserAccount> findByUsername(String username);

  Optional<UserAccount> findByCrewMemberId(UUID crewMemberId);

  boolean existsByCrewMemberId(UUID crewMemberId);

  /** Accounts of the given crew members; crew without an account are simply absent. */
  List<UserAccount> findByCrewMemberIdIn(Collection<UUID> crewMemberIds);

  /** Enabled accounts of one role, e.g. every scheduler to notify (PRD 18.2). */
  List<UserAccount> findByRoleAndEnabledTrueOrderByUsername(UserRole role);

  /**
   * Counts one failed login. When the count reaches {@code maxAttempts} the account is locked until
   * {@code lockUntil} and the counter restarts, so a new series of failures is needed after the
   * lock ends. Atomic in SQL, so concurrent failures are never lost and never clash with the
   * optimistic version used by the API.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
          update users set
            locked_until = case when failed_login_count + 1 >= :maxAttempts
                                then :lockUntil else locked_until end,
            failed_login_count = case when failed_login_count + 1 >= :maxAttempts
                                      then 0 else failed_login_count + 1 end
          where id = :id
          """,
      nativeQuery = true)
  int registerFailedLogin(
      @Param("id") UUID id,
      @Param("maxAttempts") int maxAttempts,
      @Param("lockUntil") Instant lockUntil);

  /** Clears the failure counter and any expired lock after a successful login. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value = "update users set failed_login_count = 0, locked_until = null where id = :id",
      nativeQuery = true)
  int registerSuccessfulLogin(@Param("id") UUID id);
}
