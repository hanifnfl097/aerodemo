package com.aerodemo.roster.persistence.reference;

import com.aerodemo.roster.persistence.common.BaseEntity;
import com.aerodemo.roster.rules.Position;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Number of crew required per position for an aircraft type (PRD 6, 7.1). */
@Entity
@Table(name = "aircraft_type_complements")
public class AircraftTypeComplement extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "aircraft_type_id", nullable = false, updatable = false)
  private AircraftType aircraftType;

  @Enumerated(EnumType.STRING)
  @Column(name = "position", nullable = false, length = 20)
  private Position position;

  @Column(name = "required_count", nullable = false)
  private short requiredCount;

  protected AircraftTypeComplement() {}

  AircraftTypeComplement(AircraftType aircraftType, Position position, int requiredCount) {
    this.aircraftType = aircraftType;
    this.position = position;
    setRequiredCount(requiredCount);
  }

  void setRequiredCount(int requiredCount) {
    this.requiredCount = (short) requiredCount;
  }

  public Position getPosition() {
    return position;
  }

  public int getRequiredCount() {
    return requiredCount;
  }
}
