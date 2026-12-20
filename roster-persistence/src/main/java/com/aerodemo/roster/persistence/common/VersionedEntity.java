package com.aerodemo.roster.persistence.common;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import java.time.Instant;
import org.hibernate.annotations.CurrentTimestamp;
import org.hibernate.annotations.SourceType;
import org.hibernate.generator.EventType;

/**
 * Tables marked (V) in PRD 7: optimistic locking through {@code version}, exposed to clients as
 * ETag / If-Match (PRD 12, 15.1).
 */
@MappedSuperclass
public abstract class VersionedEntity extends BaseEntity {

  @CurrentTimestamp(
      event = {EventType.INSERT, EventType.UPDATE},
      source = SourceType.DB)
  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version
  @Column(name = "version", nullable = false)
  private Long version;

  protected VersionedEntity() {}

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  /** Current optimistic-lock version; 0 for a freshly inserted row. */
  public long getVersion() {
    return version == null ? 0L : version;
  }
}
