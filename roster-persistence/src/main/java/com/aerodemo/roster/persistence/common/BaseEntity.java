package com.aerodemo.roster.persistence.common;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.CurrentTimestamp;
import org.hibernate.annotations.SourceType;
import org.hibernate.generator.EventType;
import org.springframework.data.domain.Persistable;

/**
 * Common columns of every table (PRD 7): a uuid primary key assigned by the application and a
 * created_at filled by the database.
 */
@MappedSuperclass
public abstract class BaseEntity implements Persistable<UUID> {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @CurrentTimestamp(event = EventType.INSERT, source = SourceType.DB)
  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Transient private boolean isNew = true;

  protected BaseEntity() {
    this.id = UUID.randomUUID();
  }

  @Override
  public UUID getId() {
    return id;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  /** Lets Spring Data persist (not merge) application-assigned ids. */
  @Override
  public boolean isNew() {
    return isNew;
  }

  @PostPersist
  @PostLoad
  void markNotNew() {
    this.isNew = false;
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) {
      return true;
    }
    if (other == null || getClass() != other.getClass()) {
      return false;
    }
    return Objects.equals(id, ((BaseEntity) other).id);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(id);
  }
}
