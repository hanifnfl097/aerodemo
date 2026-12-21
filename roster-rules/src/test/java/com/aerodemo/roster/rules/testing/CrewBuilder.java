package com.aerodemo.roster.rules.testing;

import com.aerodemo.roster.rules.Absence;
import com.aerodemo.roster.rules.AbsenceType;
import com.aerodemo.roster.rules.Credential;
import com.aerodemo.roster.rules.CredentialType;
import com.aerodemo.roster.rules.Crew;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.Qualification;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A valid crew member by default: active, based at CGK, rated on A320 since 2020 and holding every
 * credential until mid-2028. Each setter makes one thing differ.
 */
public final class CrewBuilder {

  private final UUID id;
  private final String employeeNo;
  private String fullName;
  private Position position;
  private UUID base = Ids.CGK;
  private boolean active = true;
  private final List<Qualification> qualifications = new ArrayList<>();
  private final List<Credential> credentials = new ArrayList<>();
  private final List<Absence> absences = new ArrayList<>();
  private final Map<Integer, Duration> baselines = new HashMap<>();
  private boolean defaultQualification = true;
  private boolean defaultCredentials = true;

  private CrewBuilder(String employeeNo, Position position) {
    this.id = UUID.nameUUIDFromBytes(employeeNo.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    this.employeeNo = employeeNo;
    this.fullName = "Kru " + employeeNo;
    this.position = position;
  }

  public static CrewBuilder captain(String employeeNo) {
    return new CrewBuilder(employeeNo, Position.CAPTAIN);
  }

  public static CrewBuilder firstOfficer(String employeeNo) {
    return new CrewBuilder(employeeNo, Position.FIRST_OFFICER);
  }

  public static CrewBuilder purser(String employeeNo) {
    return new CrewBuilder(employeeNo, Position.PURSER);
  }

  public static CrewBuilder attendant(String employeeNo) {
    return new CrewBuilder(employeeNo, Position.FLIGHT_ATTENDANT);
  }

  public CrewBuilder named(String name) {
    this.fullName = name;
    return this;
  }

  public CrewBuilder inactive() {
    this.active = false;
    return this;
  }

  public CrewBuilder basedAt(UUID airport) {
    this.base = airport;
    return this;
  }

  /** Replaces the default A320 rating with the given one. */
  public CrewBuilder rated(UUID aircraftType, LocalDate from, LocalDate until) {
    if (defaultQualification) {
      defaultQualification = false;
    }
    qualifications.add(new Qualification(aircraftType, from, until));
    return this;
  }

  /** Replaces all default credentials of this type with the given one. */
  public CrewBuilder credential(CredentialType type, LocalDate from, LocalDate until) {
    credentials.add(new Credential(type, from, until));
    overridden.add(type);
    return this;
  }

  public CrewBuilder withoutCredentials() {
    defaultCredentials = false;
    return this;
  }

  public CrewBuilder absence(AbsenceType type, LocalDate start, LocalDate end) {
    absences.add(new Absence(type, start, end));
    return this;
  }

  public CrewBuilder baseline(int year, Duration flightTime) {
    baselines.put(year, flightTime);
    return this;
  }

  private final java.util.Set<CredentialType> overridden =
      java.util.EnumSet.noneOf(CredentialType.class);

  public Crew build() {
    List<Qualification> ratings = new ArrayList<>(qualifications);
    if (defaultQualification) {
      ratings.add(new Qualification(Ids.A320, LocalDate.of(2020, 1, 1), null));
    }
    List<Credential> held = new ArrayList<>(credentials);
    if (defaultCredentials) {
      for (CredentialType type : CredentialType.values()) {
        if (!overridden.contains(type)) {
          held.add(new Credential(type, LocalDate.of(2026, 1, 1), LocalDate.of(2028, 6, 30)));
        }
      }
    }
    return new Crew(
        id,
        employeeNo,
        fullName,
        position.roleGroup(),
        position,
        base,
        active,
        ratings,
        held,
        absences,
        baselines);
  }
}
