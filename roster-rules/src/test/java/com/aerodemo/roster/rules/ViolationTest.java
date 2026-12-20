package com.aerodemo.roster.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ViolationTest {

  @Test
  void missingCollectionsBecomeEmptyAndGivenOnesAreCopied() {
    Violation bare =
        new Violation(
            "ASSIGNMENT_OVERLAP",
            Severity.ERROR,
            "R12",
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            "pesan");

    assertThat(bare.assignmentIds()).isEmpty();
    assertThat(bare.pairingIds()).isEmpty();
    assertThat(bare.params()).isEmpty();

    List<UUID> pairings = new ArrayList<>(List.of(UUID.randomUUID()));
    Violation full =
        new Violation(
            "ASSIGNMENT_OVERLAP",
            Severity.ERROR,
            "R12",
            UUID.randomUUID(),
            "AD-1001",
            List.of(),
            pairings,
            null,
            null,
            null,
            null,
            null,
            Map.of("pairing", "P2701-T6-A"),
            "pesan");
    pairings.clear();

    assertThat(full.pairingIds()).hasSize(1);
    assertThat(full.params()).containsEntry("pairing", "P2701-T6-A");
  }
}
