package com.aerodemo.roster.rules;

/** How R02 reads "7 days" (PRD 10): a rolling 168-hour window or a Monday-to-Sunday week. */
public enum WeekMode {
  ROLLING_7_DAYS,
  CALENDAR_WEEK
}
