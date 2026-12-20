package com.aerodemo.roster.persistence.crew;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import com.aerodemo.roster.rules.Position;
import com.aerodemo.roster.rules.RoleGroup;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** Crew member (PRD 7.3). The role group is always derived from the position. */
@Entity
@Table(name = "crew_members")
public class CrewMember extends VersionedEntity {

  @Column(name = "employee_no", nullable = false, length = 12)
  private String employeeNo;

  @Column(name = "full_name", nullable = false, length = 120)
  private String fullName;

  @Enumerated(EnumType.STRING)
  @Column(name = "role_group", nullable = false, length = 10)
  private RoleGroup roleGroup;

  @Enumerated(EnumType.STRING)
  @Column(name = "position", nullable = false, length = 20)
  private Position position;

  @Column(name = "base_airport_id", nullable = false)
  private UUID baseAirportId;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 10)
  private CrewStatus status;

  @Column(name = "hired_on", nullable = false)
  private LocalDate hiredOn;

  protected CrewMember() {}

  public CrewMember(
      String employeeNo,
      String fullName,
      Position position,
      UUID baseAirportId,
      CrewStatus status,
      LocalDate hiredOn) {
    update(employeeNo, fullName, position, baseAirportId, status, hiredOn);
  }

  public final void update(
      String employeeNo,
      String fullName,
      Position position,
      UUID baseAirportId,
      CrewStatus status,
      LocalDate hiredOn) {
    this.employeeNo = employeeNo;
    this.fullName = fullName;
    this.position = position;
    this.roleGroup = position.roleGroup();
    this.baseAirportId = baseAirportId;
    this.status = status;
    this.hiredOn = hiredOn;
  }

  public String getEmployeeNo() {
    return employeeNo;
  }

  public String getFullName() {
    return fullName;
  }

  public RoleGroup getRoleGroup() {
    return roleGroup;
  }

  public Position getPosition() {
    return position;
  }

  public UUID getBaseAirportId() {
    return baseAirportId;
  }

  public CrewStatus getStatus() {
    return status;
  }

  public LocalDate getHiredOn() {
    return hiredOn;
  }
}
