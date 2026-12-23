package com.aerodemo.roster.persistence.crew;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CrewCredentialRepository extends JpaRepository<CrewCredential, UUID> {

  List<CrewCredential> findByCrewMemberIdOrderByTypeAscValidUntilAsc(UUID crewMemberId);

  Optional<CrewCredential> findByIdAndCrewMemberId(UUID id, UUID crewMemberId);

  /**
   * Credentials of active crew members that end on or before {@code until} and are the latest of
   * their type for that crew member, so a renewed credential no longer counts (PRD 18.2 reminders).
   */
  @Query(
      """
      select c from CrewCredential c, CrewMember m
       where m.id = c.crewMemberId
         and m.status = com.aerodemo.roster.persistence.crew.CrewStatus.ACTIVE
         and c.validUntil <= :until
         and not exists (
               select 1 from CrewCredential later
                where later.crewMemberId = c.crewMemberId
                  and later.type = c.type
                  and later.validUntil > c.validUntil)
       order by m.employeeNo, c.type, c.validUntil
      """)
  List<CrewCredential> findLatestEndingOnOrBefore(@Param("until") LocalDate until);
}
