package com.aerodemo.roster.rules;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * A sequence of legs that starts and ends at a base (PRD 6, 9). Legs are kept sorted by leg number;
 * the effective span is {@code [spanStart, spanEnd)}.
 */
public record Pairing(
    UUID id,
    String code,
    UUID aircraftTypeId,
    String aircraftTypeCode,
    UUID baseAirportId,
    List<Leg> legs) {

  public Pairing {
    if (legs == null || legs.isEmpty()) {
      throw new IllegalArgumentException("A pairing needs at least one leg");
    }
    legs = legs.stream().sorted(Comparator.comparingInt(Leg::legNo)).toList();
  }

  /** Departure of the first leg. */
  public Instant spanStart() {
    return legs.getFirst().departure();
  }

  /** Arrival of the last leg. */
  public Instant spanEnd() {
    return legs.getLast().arrival();
  }
}
