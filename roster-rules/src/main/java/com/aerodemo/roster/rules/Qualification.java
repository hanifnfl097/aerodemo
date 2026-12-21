package com.aerodemo.roster.rules;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Type rating (PRD 9): valid on dates from {@code validFrom} to {@code validUntil}, inclusive. */
public record Qualification(UUID aircraftTypeId, LocalDate validFrom, LocalDate validUntil) {

  public Qualification {
    Objects.requireNonNull(aircraftTypeId, "aircraftTypeId");
    Objects.requireNonNull(validFrom, "validFrom");
  }

  /** True when the rating covers the date; an empty {@code validUntil} has no end. */
  public boolean covers(UUID typeId, LocalDate date) {
    return aircraftTypeId.equals(typeId)
        && !date.isBefore(validFrom)
        && (validUntil == null || !date.isAfter(validUntil));
  }
}
