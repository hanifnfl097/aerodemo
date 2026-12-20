package com.aerodemo.roster.rules;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One rule violation with its explanation (PRD 9). {@code message} is always filled; the numeric
 * and window fields are null when the rule has no such notion.
 */
public record Violation(
    String code,
    Severity severity,
    String ruleId,
    UUID crewId,
    String employeeNo,
    List<UUID> assignmentIds,
    List<UUID> pairingIds,
    Instant windowStart,
    Instant windowEnd,
    BigDecimal actual,
    BigDecimal limit,
    String unit,
    Map<String, String> params,
    String message) {

  public Violation {
    assignmentIds = assignmentIds == null ? List.of() : List.copyOf(assignmentIds);
    pairingIds = pairingIds == null ? List.of() : List.copyOf(pairingIds);
    params = params == null ? Map.of() : Map.copyOf(params);
  }
}
