package com.aerodemo.roster.rules;

import java.util.Objects;
import java.util.UUID;

/**
 * One crew member on one position of a pairing (PRD 9). {@code id} is null for a proposal that is
 * not stored yet; its violations then refer to it through the pairing and crew ids.
 */
public record Assignment(UUID id, UUID pairingId, UUID crewId, Position position, int slotNo) {

  public Assignment {
    Objects.requireNonNull(pairingId, "pairingId");
    Objects.requireNonNull(crewId, "crewId");
    Objects.requireNonNull(position, "position");
  }
}
