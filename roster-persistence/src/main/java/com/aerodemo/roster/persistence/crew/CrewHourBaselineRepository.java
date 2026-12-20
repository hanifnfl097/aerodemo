package com.aerodemo.roster.persistence.crew;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CrewHourBaselineRepository extends JpaRepository<CrewHourBaseline, UUID> {

  List<CrewHourBaseline> findByCrewMemberId(UUID crewMemberId);
}
