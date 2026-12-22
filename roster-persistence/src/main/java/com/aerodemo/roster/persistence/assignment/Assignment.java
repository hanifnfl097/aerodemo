package com.aerodemo.roster.persistence.assignment;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import com.aerodemo.roster.rules.Position;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A crew member in one slot of a pairing (PRD 7.5). The span is a copy of the pairing's span so the
 * exclusion constraint {@code ex_assignment_no_overlap} can reject overlapping duties.
 */
@Entity
@Table(name = "assignments")
public class Assignment extends VersionedEntity {

  @Column(name = "pairing_id", nullable = false, updatable = false)
  private UUID pairingId;

  @Column(name = "crew_member_id", nullable = false)
  private UUID crewMemberId;

  @Enumerated(EnumType.STRING)
  @Column(name = "position", nullable = false, length = 20, updatable = false)
  private Position position;

  @Column(name = "slot_no", nullable = false, updatable = false)
  private short slotNo;

  @Enumerated(EnumType.STRING)
  @Column(name = "source", nullable = false, length = 10)
  private AssignmentSource source;

  @Column(name = "solver_run_id")
  private UUID solverRunId;

  @Column(name = "span_start", nullable = false)
  private Instant spanStart;

  @Column(name = "span_end", nullable = false)
  private Instant spanEnd;

  @Column(name = "created_by", updatable = false)
  private UUID createdBy;

  protected Assignment() {}

  public Assignment(
      UUID pairingId,
      UUID crewMemberId,
      Position position,
      int slotNo,
      AssignmentSource source,
      Instant spanStart,
      Instant spanEnd,
      UUID createdBy) {
    this.pairingId = pairingId;
    this.crewMemberId = crewMemberId;
    this.position = position;
    this.slotNo = (short) slotNo;
    this.source = source;
    this.spanStart = spanStart;
    this.spanEnd = spanEnd;
    this.createdBy = createdBy;
  }

  public void changeCrew(UUID crewMemberId) {
    this.crewMemberId = crewMemberId;
  }

  /** An approved swap hands the assignment to another crew member (PRD 13.9: source SWAP). */
  public void swapTo(UUID crewMemberId) {
    this.crewMemberId = crewMemberId;
    this.source = AssignmentSource.SWAP;
    this.solverRunId = null;
  }

  /** Marks an assignment created from an accepted solver suggestion (PRD 13.10). */
  public void markFromSolver(UUID solverRunId) {
    if (source != AssignmentSource.SOLVER) {
      throw new IllegalStateException("Only a SOLVER assignment links to a solver run");
    }
    this.solverRunId = solverRunId;
  }

  /** Keeps the copy in step with the pairing after its legs or flights change. */
  public void copySpan(Instant spanStart, Instant spanEnd) {
    this.spanStart = spanStart;
    this.spanEnd = spanEnd;
  }

  public UUID getPairingId() {
    return pairingId;
  }

  public UUID getCrewMemberId() {
    return crewMemberId;
  }

  public Position getPosition() {
    return position;
  }

  public int getSlotNo() {
    return slotNo;
  }

  public AssignmentSource getSource() {
    return source;
  }

  public UUID getSolverRunId() {
    return solverRunId;
  }

  public Instant getSpanStart() {
    return spanStart;
  }

  public Instant getSpanEnd() {
    return spanEnd;
  }

  public UUID getCreatedBy() {
    return createdBy;
  }
}
