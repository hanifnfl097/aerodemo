package com.aerodemo.roster.persistence.assignment;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AssignmentRepository
    extends JpaRepository<Assignment, UUID>, JpaSpecificationExecutor<Assignment> {

  List<Assignment> findByPairingIdOrderByPositionAscSlotNoAsc(UUID pairingId);

  boolean existsByPairingId(UUID pairingId);

  boolean existsByPairingIdAndCrewMemberId(UUID pairingId, UUID crewMemberId);

  boolean existsByPairingIdAndPositionAndSlotNo(
      UUID pairingId, com.aerodemo.roster.rules.Position position, short slotNo);

  /** Filled slots per pairing, for list views: rows of {@code [pairingId, count]}. */
  @Query(
      "select a.pairingId, count(a) from Assignment a where a.pairingId in :ids group by"
          + " a.pairingId")
  List<Object[]> countByPairingIds(@Param("ids") Collection<UUID> pairingIds);

  /** Assignments of the crew member whose span overlaps {@code [start, end)}. */
  @Query(
      "select a from Assignment a where a.crewMemberId = :crew and a.spanStart < :end"
          + " and a.spanEnd > :start order by a.spanStart")
  List<Assignment> findOverlapping(
      @Param("crew") UUID crewMemberId, @Param("start") Instant start, @Param("end") Instant end);

  List<Assignment> findByPairingIdIn(Collection<UUID> pairingIds);
}
