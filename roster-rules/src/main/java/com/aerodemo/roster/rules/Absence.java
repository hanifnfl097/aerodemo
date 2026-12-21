package com.aerodemo.roster.rules;

import java.time.LocalDate;
import java.util.Objects;

/** Date range a crew member cannot fly (PRD 9); both dates inclusive. */
public record Absence(AbsenceType type, LocalDate startDate, LocalDate endDate) {

  public Absence {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(startDate, "startDate");
    Objects.requireNonNull(endDate, "endDate");
  }
}
