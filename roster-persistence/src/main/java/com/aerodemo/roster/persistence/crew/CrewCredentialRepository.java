package com.aerodemo.roster.persistence.crew;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrewCredentialRepository extends JpaRepository<CrewCredential, UUID> {

  List<CrewCredential> findByCrewMemberIdOrderByTypeAscValidUntilAsc(UUID crewMemberId);

  Optional<CrewCredential> findByIdAndCrewMemberId(UUID id, UUID crewMemberId);
}
