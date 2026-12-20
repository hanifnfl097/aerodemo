package com.aerodemo.roster.persistence.roster;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A scheduled flight of one roster period (PRD 7.4). Times are UTC instants. */
@Entity
@Table(name = "flights")
public class Flight extends VersionedEntity {

  @Column(name = "roster_period_id", nullable = false, updatable = false)
  private UUID rosterPeriodId;

  @Column(name = "flight_no", nullable = false, length = 8)
  private String flightNo;

  @Column(name = "origin_id", nullable = false)
  private UUID originId;

  @Column(name = "destination_id", nullable = false)
  private UUID destinationId;

  @Column(name = "sched_departure", nullable = false)
  private Instant schedDeparture;

  @Column(name = "sched_arrival", nullable = false)
  private Instant schedArrival;

  @Column(name = "aircraft_type_id", nullable = false)
  private UUID aircraftTypeId;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 10)
  private FlightStatus status;

  protected Flight() {}

  public Flight(
      UUID rosterPeriodId,
      String flightNo,
      UUID originId,
      UUID destinationId,
      Instant schedDeparture,
      Instant schedArrival,
      UUID aircraftTypeId,
      FlightStatus status) {
    this.rosterPeriodId = rosterPeriodId;
    update(flightNo, originId, destinationId, schedDeparture, schedArrival, aircraftTypeId, status);
  }

  public final void update(
      String flightNo,
      UUID originId,
      UUID destinationId,
      Instant schedDeparture,
      Instant schedArrival,
      UUID aircraftTypeId,
      FlightStatus status) {
    this.flightNo = flightNo;
    this.originId = originId;
    this.destinationId = destinationId;
    this.schedDeparture = schedDeparture;
    this.schedArrival = schedArrival;
    this.aircraftTypeId = aircraftTypeId;
    this.status = status;
  }

  public UUID getRosterPeriodId() {
    return rosterPeriodId;
  }

  public String getFlightNo() {
    return flightNo;
  }

  public UUID getOriginId() {
    return originId;
  }

  public UUID getDestinationId() {
    return destinationId;
  }

  public Instant getSchedDeparture() {
    return schedDeparture;
  }

  public Instant getSchedArrival() {
    return schedArrival;
  }

  public UUID getAircraftTypeId() {
    return aircraftTypeId;
  }

  public FlightStatus getStatus() {
    return status;
  }
}
