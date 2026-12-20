package com.aerodemo.roster.persistence.crew;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import com.aerodemo.roster.rules.CredentialType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** Licence, medical or recurrent training with a validity window (PRD 6, 7.3). */
@Entity
@Table(name = "crew_credentials")
public class CrewCredential extends VersionedEntity {

  @Column(name = "crew_member_id", nullable = false, updatable = false)
  private UUID crewMemberId;

  @Enumerated(EnumType.STRING)
  @Column(name = "type", nullable = false, length = 24)
  private CredentialType type;

  @Column(name = "valid_from", nullable = false)
  private LocalDate validFrom;

  @Column(name = "valid_until", nullable = false)
  private LocalDate validUntil;

  @Column(name = "reference_no", length = 40)
  private String referenceNo;

  protected CrewCredential() {}

  public CrewCredential(
      UUID crewMemberId,
      CredentialType type,
      LocalDate validFrom,
      LocalDate validUntil,
      String referenceNo) {
    this.crewMemberId = crewMemberId;
    update(type, validFrom, validUntil, referenceNo);
  }

  public final void update(
      CredentialType type, LocalDate validFrom, LocalDate validUntil, String referenceNo) {
    this.type = type;
    this.validFrom = validFrom;
    this.validUntil = validUntil;
    this.referenceNo = referenceNo;
  }

  public UUID getCrewMemberId() {
    return crewMemberId;
  }

  public CredentialType getType() {
    return type;
  }

  public LocalDate getValidFrom() {
    return validFrom;
  }

  public LocalDate getValidUntil() {
    return validUntil;
  }

  public String getReferenceNo() {
    return referenceNo;
  }
}
