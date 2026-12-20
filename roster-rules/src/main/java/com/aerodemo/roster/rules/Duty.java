package com.aerodemo.roster.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Legs of one pairing that share a duty number, from report to release (PRD 9). {@code
 * assignmentId} is null for an unsaved proposal or when the duty is shown for a pairing alone.
 */
public record Duty(
    UUID assignmentId,
    UUID pairingId,
    int dutyNo,
    Instant report,
    Instant release,
    Duration flightTime,
    List<Leg> legs) {

  public Duty {
    legs = List.copyOf(legs);
  }

  /** Flight duty period: report to release. */
  public Duration fdp() {
    return Duration.between(report, release);
  }
}
