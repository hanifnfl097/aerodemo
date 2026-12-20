package com.aerodemo.roster.persistence.roster;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Table {@code pairings} (PRD 7.4); named RosterPairing to keep it apart from the rule engine's
 * {@code Pairing}. The span is computed by the service from the legs, never sent by clients.
 */
@Entity
@Table(name = "pairings")
public class RosterPairing extends VersionedEntity {

  @Column(name = "roster_period_id", nullable = false, updatable = false)
  private UUID rosterPeriodId;

  @Column(name = "code", nullable = false, length = 16)
  private String code;

  @Column(name = "base_airport_id", nullable = false)
  private UUID baseAirportId;

  @Column(name = "aircraft_type_id", nullable = false)
  private UUID aircraftTypeId;

  @Column(name = "span_start", nullable = false)
  private Instant spanStart;

  @Column(name = "span_end", nullable = false)
  private Instant spanEnd;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 10)
  private PairingStatus status;

  @OneToMany(mappedBy = "pairing", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("legNo")
  private List<PairingLeg> legs = new ArrayList<>();

  protected RosterPairing() {}

  public RosterPairing(UUID rosterPeriodId, String code, UUID baseAirportId, UUID aircraftTypeId) {
    this.rosterPeriodId = rosterPeriodId;
    this.code = code;
    this.baseAirportId = baseAirportId;
    this.aircraftTypeId = aircraftTypeId;
    this.status = PairingStatus.ACTIVE;
  }

  /** Removes every leg; flush before adding new ones so unique constraints never see both. */
  public void clearLegs() {
    legs.clear();
  }

  public void addLeg(UUID flightId, int dutyNo, int legNo) {
    legs.add(new PairingLeg(this, flightId, dutyNo, legNo));
  }

  /** Span copied from the first departure and last arrival of the legs. */
  public void setSpan(Instant spanStart, Instant spanEnd) {
    this.spanStart = spanStart;
    this.spanEnd = spanEnd;
  }

  public UUID getRosterPeriodId() {
    return rosterPeriodId;
  }

  public String getCode() {
    return code;
  }

  public UUID getBaseAirportId() {
    return baseAirportId;
  }

  public UUID getAircraftTypeId() {
    return aircraftTypeId;
  }

  public Instant getSpanStart() {
    return spanStart;
  }

  public Instant getSpanEnd() {
    return spanEnd;
  }

  public PairingStatus getStatus() {
    return status;
  }

  public List<PairingLeg> getLegs() {
    return Collections.unmodifiableList(legs);
  }
}
