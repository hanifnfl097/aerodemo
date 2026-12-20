package com.aerodemo.roster.persistence.reference;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AirportRepository extends JpaRepository<Airport, UUID> {

  Optional<Airport> findByIataCode(String iataCode);

  /**
   * Case-insensitive match on IATA, ICAO, name or city. Pass an empty string (never null, which
   * PostgreSQL cannot type) to list every airport.
   */
  @Query(
      """
      select a from Airport a
      where lower(a.iataCode) like lower(concat('%', :q, '%'))
         or lower(a.icaoCode) like lower(concat('%', :q, '%'))
         or lower(a.name) like lower(concat('%', :q, '%'))
         or lower(a.city) like lower(concat('%', :q, '%'))
      """)
  Page<Airport> search(@Param("q") String q, Pageable pageable);
}
