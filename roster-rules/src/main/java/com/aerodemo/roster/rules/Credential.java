package com.aerodemo.roster.rules;

import java.time.LocalDate;
import java.util.Objects;

/** Time-limited document or training (PRD 9), valid on both end dates. */
public record Credential(CredentialType type, LocalDate validFrom, LocalDate validUntil) {

  public Credential {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(validFrom, "validFrom");
    Objects.requireNonNull(validUntil, "validUntil");
  }
}
