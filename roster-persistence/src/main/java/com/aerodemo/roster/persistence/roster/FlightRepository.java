package com.aerodemo.roster.persistence.roster;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface FlightRepository
    extends JpaRepository<Flight, UUID>, JpaSpecificationExecutor<Flight> {

  List<Flight> findByIdIn(Collection<UUID> ids);

  boolean existsByRosterPeriodId(UUID rosterPeriodId);
}
