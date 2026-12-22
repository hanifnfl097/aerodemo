package com.aerodemo.roster.persistence.roster;

/**
 * Enum {@code period_status} (PRD 7, 16). DRAFT is published, a published period is reopened to
 * DRAFT or archived; ARCHIVED is final. Only a published period can go back to DRAFT.
 */
public enum PeriodStatus {
  DRAFT,
  PUBLISHED,
  ARCHIVED;

  /** True for the transitions of PRD 16. */
  public boolean canMoveTo(PeriodStatus target) {
    return switch (this) {
      case DRAFT -> target == PUBLISHED;
      case PUBLISHED -> target == DRAFT || target == ARCHIVED;
      case ARCHIVED -> false;
    };
  }
}
