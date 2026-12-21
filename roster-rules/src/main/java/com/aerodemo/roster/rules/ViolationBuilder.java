package com.aerodemo.roster.rules;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Builds a {@link Violation} without its message; the engine renders that from the catalog. */
public final class ViolationBuilder {

  private final String code;
  private final Severity severity;
  private final String ruleId;
  private UUID crewId;
  private String employeeNo;
  private final Set<UUID> assignmentIds = new LinkedHashSet<>();
  private final Set<UUID> pairingIds = new LinkedHashSet<>();
  private Instant windowStart;
  private Instant windowEnd;
  private BigDecimal actual;
  private BigDecimal limit;
  private String unit;
  private final Map<String, String> params = new LinkedHashMap<>();

  private ViolationBuilder(String code, Severity severity, String ruleId) {
    this.code = code;
    this.severity = severity;
    this.ruleId = ruleId;
  }

  public static ViolationBuilder of(String code, Severity severity, String ruleId) {
    return new ViolationBuilder(code, severity, ruleId);
  }

  /** Sets the crew member and the {@code {crew}} parameter. */
  public ViolationBuilder crew(Crew crew) {
    this.crewId = crew.id();
    this.employeeNo = crew.employeeNo();
    return param("crew", crew.label());
  }

  public ViolationBuilder item(CrewSchedule.Item item) {
    return assignment(item.assignment()).pairing(item.pairing().id());
  }

  public ViolationBuilder items(Collection<CrewSchedule.Item> items) {
    items.forEach(this::item);
    return this;
  }

  /** Adds the assignment's id when it has one (proposals have none) and its pairing. */
  public ViolationBuilder assignment(Assignment assignment) {
    if (assignment.id() != null) {
      assignmentIds.add(assignment.id());
    }
    pairingIds.add(assignment.pairingId());
    return this;
  }

  public ViolationBuilder pairing(UUID pairingId) {
    pairingIds.add(pairingId);
    return this;
  }

  public ViolationBuilder window(Instant start, Instant end) {
    this.windowStart = start;
    this.windowEnd = end;
    return this;
  }

  /** {@code actual} and {@code limit} in decimal hours, plus their formatted parameters. */
  public ViolationBuilder hours(Duration actualValue, Duration limitValue) {
    this.actual = Fmt.hours(actualValue);
    this.limit = Fmt.hours(limitValue);
    this.unit = "HOURS";
    return param("actual", Fmt.duration(actualValue)).param("limit", Fmt.duration(limitValue));
  }

  public ViolationBuilder numbers(long actualValue, long limitValue, String unitName) {
    this.actual = BigDecimal.valueOf(actualValue);
    this.limit = BigDecimal.valueOf(limitValue);
    this.unit = unitName;
    return this;
  }

  public ViolationBuilder param(String name, String value) {
    params.put(name, value);
    return this;
  }

  public Violation build() {
    return new Violation(
        code,
        severity,
        ruleId,
        crewId,
        employeeNo,
        List.copyOf(assignmentIds),
        List.copyOf(pairingIds),
        windowStart,
        windowEnd,
        actual,
        limit,
        unit,
        params,
        null);
  }
}
