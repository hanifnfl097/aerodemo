package com.aerodemo.roster.persistence.crew;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import com.aerodemo.roster.rules.AbsenceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Date range (inclusive) when a crew member cannot be assigned (PRD 6, 7.3). Absences created from
 * an approved leave request carry its id; manual ones do not.
 */
@Entity
@Table(name = "crew_absences")
public class CrewAbsence extends VersionedEntity {

  @Column(name = "crew_member_id", nullable = false, updatable = false)
  private UUID crewMemberId;

  @Enumerated(EnumType.STRING)
  @Column(name = "type", nullable = false, length = 16)
  private AbsenceType type;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Column(name = "end_date", nullable = false)
  private LocalDate endDate;

  @Column(name = "leave_request_id")
  private UUID leaveRequestId;

  @Column(name = "note", length = 200)
  private String note;

  protected CrewAbsence() {}

  public CrewAbsence(
      UUID crewMemberId,
      AbsenceType type,
      LocalDate startDate,
      LocalDate endDate,
      UUID leaveRequestId,
      String note) {
    this.crewMemberId = crewMemberId;
    this.type = type;
    this.startDate = startDate;
    this.endDate = endDate;
    this.leaveRequestId = leaveRequestId;
    this.note = note;
  }

  public UUID getCrewMemberId() {
    return crewMemberId;
  }

  public AbsenceType getType() {
    return type;
  }

  public LocalDate getStartDate() {
    return startDate;
  }

  public LocalDate getEndDate() {
    return endDate;
  }

  public UUID getLeaveRequestId() {
    return leaveRequestId;
  }

  public String getNote() {
    return note;
  }
}
