package com.aerodemo.roster.persistence.crew;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrewQualificationRepository extends JpaRepository<CrewQualification, UUID> {

  List<CrewQualification> findByCrewMemberIdOrderByValidFromAsc(UUID crewMemberId);

  Optional<CrewQualification> findByIdAndCrewMemberId(UUID id, UUID crewMemberId);
}
