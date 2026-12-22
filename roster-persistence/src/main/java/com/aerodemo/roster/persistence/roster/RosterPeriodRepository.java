package com.aerodemo.roster.persistence.roster;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RosterPeriodRepository
    extends JpaRepository<RosterPeriod, UUID>, JpaSpecificationExecutor<RosterPeriod> {

  Optional<RosterPeriod> findByName(String name);

  /**
   * Shared lock on the period row (PRD 15.1 item 3): writers of roster data take it, publishing
   * takes a write lock and so waits for them.
   */
  @Lock(LockModeType.PESSIMISTIC_READ)
  @Query("select p from RosterPeriod p where p.id = :id")
  Optional<RosterPeriod> findForRosterWrite(@Param("id") UUID id);

  /** Exclusive lock for a status change: waits for running roster writes (PRD 15.1 item 3). */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select p from RosterPeriod p where p.id = :id")
  Optional<RosterPeriod> findForStatusChange(@Param("id") UUID id);
}
