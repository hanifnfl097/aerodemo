package com.aerodemo.roster.persistence.reference;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AircraftTypeRepository extends JpaRepository<AircraftType, UUID> {

  Optional<AircraftType> findByCode(String code);

  /**
   * Loads a type for a complement change. Changing only the complement rows does not dirty the type
   * itself, so the lock forces a version increment and keeps ETag / If-Match meaningful. No fetch
   * join: the lock would spread to the unversioned complement rows and fail; they load lazily.
   */
  @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
  @Query("select t from AircraftType t where t.id = :id")
  Optional<AircraftType> findForComplementUpdate(@Param("id") UUID id);
}
