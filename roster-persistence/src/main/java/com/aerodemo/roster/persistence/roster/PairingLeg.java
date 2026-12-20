package com.aerodemo.roster.persistence.roster;

import com.aerodemo.roster.persistence.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/** One flight placed in a pairing with its duty and leg number (PRD 7.4). */
@Entity
@Table(name = "pairing_legs")
public class PairingLeg extends BaseEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "pairing_id", nullable = false, updatable = false)
  private RosterPairing pairing;

  @Column(name = "flight_id", nullable = false, updatable = false)
  private UUID flightId;

  @Column(name = "duty_no", nullable = false)
  private short dutyNo;

  @Column(name = "leg_no", nullable = false)
  private short legNo;

  protected PairingLeg() {}

  PairingLeg(RosterPairing pairing, UUID flightId, int dutyNo, int legNo) {
    this.pairing = pairing;
    this.flightId = flightId;
    this.dutyNo = (short) dutyNo;
    this.legNo = (short) legNo;
  }

  public UUID getFlightId() {
    return flightId;
  }

  public int getDutyNo() {
    return dutyNo;
  }

  public int getLegNo() {
    return legNo;
  }
}
