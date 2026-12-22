package com.aerodemo.roster.persistence.request;

/**
 * Enum {@code swap_status} (PRD 7.6, 13.9, 16). The target answers first (PENDING_PEER), then a
 * scheduler decides (PENDING_SCHEDULER). The requester may cancel and the expiry job may expire
 * while either answer is pending; final states never change.
 */
public enum SwapStatus {
  PENDING_PEER,
  PENDING_SCHEDULER,
  APPROVED,
  REJECTED,
  CANCELLED,
  EXPIRED;

  /** Waiting for the target or a scheduler. */
  public boolean isOpen() {
    return this == PENDING_PEER || this == PENDING_SCHEDULER;
  }

  /** True for the transitions of PRD 16. */
  public boolean canMoveTo(SwapStatus target) {
    return switch (this) {
      case PENDING_PEER ->
          target == PENDING_SCHEDULER
              || target == REJECTED
              || target == CANCELLED
              || target == EXPIRED;
      case PENDING_SCHEDULER ->
          target == APPROVED || target == REJECTED || target == CANCELLED || target == EXPIRED;
      case APPROVED, REJECTED, CANCELLED, EXPIRED -> false;
    };
  }
}
