package com.aerodemo.roster.persistence.request;

/** Enum {@code leave_status} (PRD 7.6, 16): a pending request is decided or withdrawn, once. */
public enum LeaveStatus {
  PENDING,
  APPROVED,
  REJECTED,
  CANCELLED;

  /** True for the transitions of PRD 16. */
  public boolean canMoveTo(LeaveStatus target) {
    return this == PENDING && target != PENDING;
  }
}
