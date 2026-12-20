package com.aerodemo.roster.persistence.crew;

import com.aerodemo.roster.rules.Position;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CrewMemberRepository
    extends JpaRepository<CrewMember, UUID>, JpaSpecificationExecutor<CrewMember> {

  Optional<CrewMember> findByEmployeeNo(String employeeNo);

  List<CrewMember> findByStatusAndPositionOrderByEmployeeNoAsc(
      CrewStatus status, Position position);

  /**
   * Row lock on one crew member (PRD 15.1 item 2). Callers lock several crew members one at a time
   * in ascending id order so two transactions never wait on each other in a cycle.
   */
  @Query(value = "select id from crew_members where id = :id for update", nativeQuery = true)
  Optional<UUID> lockForRosterWrite(@Param("id") UUID id);
}
