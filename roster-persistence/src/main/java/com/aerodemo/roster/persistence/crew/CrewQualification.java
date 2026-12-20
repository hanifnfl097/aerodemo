package com.aerodemo.roster.persistence.crew;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** Type rating (PRD 6, 7.3). A null validUntil means no end date. */
@Entity
@Table(name = "crew_qualifications")
public class CrewQualification extends VersionedEntity {

  @Column(name = "crew_member_id", nullable = false, updatable = false)
  private UUID crewMemberId;

  @Column(name = "aircraft_type_id", nullable = false)
  private UUID aircraftTypeId;

  @Column(name = "valid_from", nullable = false)
  private LocalDate validFrom;

  @Column(name = "valid_until")
  private LocalDate validUntil;

  protected CrewQualification() {}

  public CrewQualification(
      UUID crewMemberId, UUID aircraftTypeId, LocalDate validFrom, LocalDate validUntil) {
    this.crewMemberId = crewMemberId;
    this.aircraftTypeId = aircraftTypeId;
    this.validFrom = validFrom;
    this.validUntil = validUntil;
  }

  public UUID getCrewMemberId() {
    return crewMemberId;
  }

  public UUID getAircraftTypeId() {
    return aircraftTypeId;
  }

  public LocalDate getValidFrom() {
    return validFrom;
  }

  public LocalDate getValidUntil() {
    return validUntil;
  }
}
