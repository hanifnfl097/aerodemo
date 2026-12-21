package com.aerodemo.roster.persistence.roster;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RosterPairingRepository
    extends JpaRepository<RosterPairing, UUID>, JpaSpecificationExecutor<RosterPairing> {

  boolean existsByRosterPeriodIdAndCode(UUID rosterPeriodId, String code);

  /** Pairing that holds the flight, if any (a flight sits in at most one pairing). */
  @Query("select l.pairing from PairingLeg l where l.flightId = :flightId")
  Optional<RosterPairing> findByFlightId(@Param("flightId") UUID flightId);

  @Query("select count(l) > 0 from PairingLeg l where l.flightId = :flightId")
  boolean isFlightInAnyPairing(@Param("flightId") UUID flightId);

  /** Rows of {@code [flightId, pairingId]} for the flights that sit in a pairing. */
  @Query("select l.flightId, l.pairing.id from PairingLeg l where l.flightId in :flightIds")
  List<Object[]> findPairingIdsByFlightIds(@Param("flightIds") Collection<UUID> flightIds);

  @Query("select p.id from RosterPairing p where p.rosterPeriodId = :periodId")
  List<UUID> findIdsByRosterPeriodId(@Param("periodId") UUID periodId);
}
