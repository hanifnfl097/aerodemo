package com.aerodemo.roster.persistence.request;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import com.aerodemo.roster.rules.AbsenceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A crew member's leave request (PRD 7.6, 13.8). Approval creates a crew absence. */
@Entity
@Table(name = "leave_requests")
public class LeaveRequest extends VersionedEntity {

  @Column(name = "crew_member_id", nullable = false, updatable = false)
  private UUID crewMemberId;

  @Enumerated(EnumType.STRING)
  @Column(name = "type", nullable = false, length = 16, updatable = false)
  private AbsenceType type;

  @Column(name = "start_date", nullable = false, updatable = false)
  private LocalDate startDate;

  @Column(name = "end_date", nullable = false, updatable = false)
  private LocalDate endDate;

  @Column(name = "reason", length = 300, updatable = false)
  private String reason;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 10)
  private LeaveStatus status;

  @Column(name = "decided_by")
  private UUID decidedBy;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "decision_note", length = 300)
  private String decisionNote;

  protected LeaveRequest() {}

  /**
   * @throws IllegalArgumentException for SICK (sick leave is not requested, PRD 7.6) or a reversed
   *     range
   */
  public LeaveRequest(
      UUID crewMemberId, AbsenceType type, LocalDate startDate, LocalDate endDate, String reason) {
    if (type == AbsenceType.SICK) {
      throw new IllegalArgumentException("Sick leave is not requested");
    }
    if (endDate.isBefore(startDate)) {
      throw new IllegalArgumentException("endDate before startDate");
    }
    this.crewMemberId = crewMemberId;
    this.type = type;
    this.startDate = startDate;
    this.endDate = endDate;
    this.reason = reason;
    this.status = LeaveStatus.PENDING;
  }

  /** PENDING to APPROVED or REJECTED by a scheduler. */
  public void decide(LeaveStatus outcome, UUID by, Instant at, String note) {
    if (outcome != LeaveStatus.APPROVED && outcome != LeaveStatus.REJECTED) {
      throw new IllegalArgumentException("A decision approves or rejects, not " + outcome);
    }
    moveTo(outcome);
    this.decidedBy = by;
    this.decidedAt = at;
    this.decisionNote = note;
  }

  /** PENDING to CANCELLED by the requesting crew member. */
  public void cancel() {
    moveTo(LeaveStatus.CANCELLED);
  }

  private void moveTo(LeaveStatus target) {
    if (!status.canMoveTo(target)) {
      throw new IllegalStateException("Leave request cannot move from " + status + " to " + target);
    }
    this.status = target;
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

  public String getReason() {
    return reason;
  }

  public LeaveStatus getStatus() {
    return status;
  }

  public UUID getDecidedBy() {
    return decidedBy;
  }

  public Instant getDecidedAt() {
    return decidedAt;
  }

  public String getDecisionNote() {
    return decisionNote;
  }
}
