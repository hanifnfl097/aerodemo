package com.aerodemo.roster.rules;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * One crew member as the rules see it (PRD 9). {@code baselineFlightTimeByYear} is the flight time
 * of a calendar year flown before the system holds data (R04).
 */
public record Crew(
    UUID id,
    String employeeNo,
    String fullName,
    RoleGroup roleGroup,
    Position position,
    UUID baseAirportId,
    boolean active,
    List<Qualification> qualifications,
    List<Credential> credentials,
    List<Absence> absences,
    Map<Integer, Duration> baselineFlightTimeByYear) {

  public Crew {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(employeeNo, "employeeNo");
    Objects.requireNonNull(roleGroup, "roleGroup");
    Objects.requireNonNull(position, "position");
    qualifications = qualifications == null ? List.of() : List.copyOf(qualifications);
    credentials = credentials == null ? List.of() : List.copyOf(credentials);
    absences = absences == null ? List.of() : List.copyOf(absences);
    baselineFlightTimeByYear =
        baselineFlightTimeByYear == null ? Map.of() : Map.copyOf(baselineFlightTimeByYear);
  }

  /** {@code {crew}} in messages: "Full Name (employeeNo)" (PRD 11 rule 1). */
  public String label() {
    return fullName + " (" + employeeNo + ")";
  }
}
