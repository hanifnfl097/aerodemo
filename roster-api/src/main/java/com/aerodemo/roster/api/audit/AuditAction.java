package com.aerodemo.roster.api.audit;

/**
 * Audit actions of PRD 15.2 used so far, each with its {@code entity_type}. The reference-data
 * actions are not in PRD 15.2; they were added with the user's approval (ADR 0002).
 */
public enum AuditAction {
  ASSIGNMENT_CREATED(EntityType.ASSIGNMENT),
  ASSIGNMENT_UPDATED(EntityType.ASSIGNMENT),
  ASSIGNMENT_DELETED(EntityType.ASSIGNMENT),
  PAIRING_CREATED(EntityType.PAIRING),
  PAIRING_UPDATED(EntityType.PAIRING),
  PAIRING_DELETED(EntityType.PAIRING),
  FLIGHT_CREATED(EntityType.FLIGHT),
  FLIGHT_UPDATED(EntityType.FLIGHT),
  FLIGHT_DELETED(EntityType.FLIGHT),
  PERIOD_CREATED(EntityType.ROSTER_PERIOD),
  PERIOD_PUBLISHED(EntityType.ROSTER_PERIOD),
  PERIOD_REOPENED(EntityType.ROSTER_PERIOD),
  PERIOD_ARCHIVED(EntityType.ROSTER_PERIOD),
  CREW_CREATED(EntityType.CREW_MEMBER),
  CREW_UPDATED(EntityType.CREW_MEMBER),
  QUALIFICATION_ADDED(EntityType.CREW_MEMBER),
  QUALIFICATION_REMOVED(EntityType.CREW_MEMBER),
  CREDENTIAL_CREATED(EntityType.CREW_MEMBER),
  CREDENTIAL_UPDATED(EntityType.CREW_MEMBER),
  ABSENCE_CREATED(EntityType.CREW_MEMBER),
  ABSENCE_DELETED(EntityType.CREW_MEMBER),
  USER_CREATED(EntityType.USER),
  USER_UPDATED(EntityType.USER),
  LOGIN_SUCCEEDED(EntityType.USER),
  LOGIN_FAILED(EntityType.USER),
  REFRESH_TOKEN_REUSED(EntityType.USER),
  AIRPORT_CREATED(EntityType.AIRPORT),
  AIRPORT_UPDATED(EntityType.AIRPORT),
  AIRCRAFT_TYPE_CREATED(EntityType.AIRCRAFT_TYPE),
  AIRCRAFT_TYPE_UPDATED(EntityType.AIRCRAFT_TYPE),
  COMPLEMENTS_REPLACED(EntityType.AIRCRAFT_TYPE);

  /** Values of {@code audit_events.entity_type}. */
  public enum EntityType {
    ASSIGNMENT,
    PAIRING,
    FLIGHT,
    ROSTER_PERIOD,
    CREW_MEMBER,
    USER,
    AIRPORT,
    AIRCRAFT_TYPE
  }

  private final EntityType entityType;

  AuditAction(EntityType entityType) {
    this.entityType = entityType;
  }

  public EntityType entityType() {
    return entityType;
  }
}
