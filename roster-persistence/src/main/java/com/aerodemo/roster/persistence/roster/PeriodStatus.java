package com.aerodemo.roster.persistence.roster;

/** Enum {@code period_status} (PRD 7, 16). Only a published period can go back to DRAFT. */
public enum PeriodStatus {
  DRAFT,
  PUBLISHED,
  ARCHIVED
}
