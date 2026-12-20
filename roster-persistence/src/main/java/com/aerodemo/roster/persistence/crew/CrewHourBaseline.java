package com.aerodemo.roster.persistence.crew;

import com.aerodemo.roster.persistence.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** Flight minutes flown in a calendar year before the system held any data; used by R04. */
@Entity
@Table(name = "crew_hour_baselines")
public class CrewHourBaseline extends BaseEntity {

  @Column(name = "crew_member_id", nullable = false, updatable = false)
  private UUID crewMemberId;

  @Column(name = "calendar_year", nullable = false)
  private short calendarYear;

  @Column(name = "flight_minutes", nullable = false)
  private int flightMinutes;

  protected CrewHourBaseline() {}

  public CrewHourBaseline(UUID crewMemberId, int calendarYear, int flightMinutes) {
    this.crewMemberId = crewMemberId;
    this.calendarYear = (short) calendarYear;
    this.flightMinutes = flightMinutes;
  }

  public UUID getCrewMemberId() {
    return crewMemberId;
  }

  public int getCalendarYear() {
    return calendarYear;
  }

  public int getFlightMinutes() {
    return flightMinutes;
  }
}
