package com.aerodemo.roster.persistence.request;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A swap request (PRD 7.6, 13.9): the requester hands one assignment to the target and, with a
 * counter assignment, takes one of the target's in return. {@code validationSnapshot} is JSON text.
 */
@Entity
@Table(name = "swap_requests")
public class SwapRequest extends VersionedEntity {

  @Column(name = "requester_assignment_id", nullable = false, updatable = false)
  private UUID requesterAssignmentId;

  @Column(name = "requester_crew_member_id", nullable = false, updatable = false)
  private UUID requesterCrewMemberId;

  @Column(name = "target_crew_member_id", nullable = false, updatable = false)
  private UUID targetCrewMemberId;

  @Column(name = "counter_assignment_id", updatable = false)
  private UUID counterAssignmentId;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 20)
  private SwapStatus status;

  @Column(name = "reason", length = 300, updatable = false)
  private String reason;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "validation_snapshot")
  private String validationSnapshot;

  @Column(name = "expires_at", nullable = false, updatable = false)
  private Instant expiresAt;

  @Column(name = "decided_by")
  private UUID decidedBy;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @Column(name = "decision_note", length = 300)
  private String decisionNote;

  protected SwapRequest() {}

  public SwapRequest(
      UUID requesterAssignmentId,
      UUID requesterCrewMemberId,
      UUID targetCrewMemberId,
      UUID counterAssignmentId,
      String reason,
      String validationSnapshot,
      Instant expiresAt) {
    this.requesterAssignmentId = requesterAssignmentId;
    this.requesterCrewMemberId = requesterCrewMemberId;
    this.targetCrewMemberId = targetCrewMemberId;
    this.counterAssignmentId = counterAssignmentId;
    this.reason = reason;
    this.validationSnapshot = validationSnapshot;
    this.expiresAt = expiresAt;
    this.status = SwapStatus.PENDING_PEER;
  }

  /**
   * Moves to {@code target}. Decisions (APPROVED, REJECTED, and EXPIRED by the job) record who and
   * when; the target's accept and the requester's cancel do not.
   *
   * @param by deciding user, null for the expiry job and for crew actions
   * @throws IllegalStateException for a transition outside PRD 16
   */
  public void moveTo(SwapStatus target, UUID by, Instant at, String note) {
    if (!status.canMoveTo(target)) {
      throw new IllegalStateException("Swap request cannot move from " + status + " to " + target);
    }
    this.status = target;
    if (target != SwapStatus.PENDING_SCHEDULER) {
      this.decidedBy = by;
      this.decidedAt = at;
      this.decisionNote = note;
    }
  }

  public void replaceValidationSnapshot(String json) {
    this.validationSnapshot = json;
  }

  public UUID getRequesterAssignmentId() {
    return requesterAssignmentId;
  }

  /** The crew member who asked (V12); the requester assignment changes hands on approval. */
  public UUID getRequesterCrewMemberId() {
    return requesterCrewMemberId;
  }

  public UUID getTargetCrewMemberId() {
    return targetCrewMemberId;
  }

  public UUID getCounterAssignmentId() {
    return counterAssignmentId;
  }

  public SwapStatus getStatus() {
    return status;
  }

  public String getReason() {
    return reason;
  }

  public String getValidationSnapshot() {
    return validationSnapshot;
  }

  public Instant getExpiresAt() {
    return expiresAt;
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
