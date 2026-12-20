package com.aerodemo.roster.persistence.crew;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CrewAbsenceRepository extends JpaRepository<CrewAbsence, UUID> {

  /** Absences of one crew member that touch the inclusive date range [from, to]. */
  @Query(
      """
      select a from CrewAbsence a
      where a.crewMemberId = :crewMemberId
        and a.endDate >= :from
        and a.startDate <= :to
      order by a.startDate
      """)
  List<CrewAbsence> findOverlapping(
      @Param("crewMemberId") UUID crewMemberId,
      @Param("from") LocalDate from,
      @Param("to") LocalDate to);

  Optional<CrewAbsence> findByIdAndCrewMemberId(UUID id, UUID crewMemberId);
}
