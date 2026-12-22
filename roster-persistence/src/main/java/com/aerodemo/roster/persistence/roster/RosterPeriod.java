package com.aerodemo.roster.persistence.roster;

import com.aerodemo.roster.persistence.common.VersionedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A month (or other date range) of roster, inclusive on both ends (PRD 7.4). */
@Entity
@Table(name = "roster_periods")
public class RosterPeriod extends VersionedEntity {

  @Column(name = "name", nullable = false, length = 60)
  private String name;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Column(name = "end_date", nullable = false)
  private LocalDate endDate;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 10)
  private PeriodStatus status;

  @Column(name = "published_at")
  private Instant publishedAt;

  @Column(name = "published_by")
  private UUID publishedBy;

  protected RosterPeriod() {}

  public RosterPeriod(String name, LocalDate startDate, LocalDate endDate) {
    this.name = name;
    this.startDate = startDate;
    this.endDate = endDate;
    this.status = PeriodStatus.DRAFT;
  }

  /** True when {@code date} lies inside the period, both ends included. */
  public boolean contains(LocalDate date) {
    return !date.isBefore(startDate) && !date.isAfter(endDate);
  }

  /** DRAFT to PUBLISHED; the caller checks the transition and the publishing rules. */
  public void publish(UUID by, Instant at) {
    moveTo(PeriodStatus.PUBLISHED);
    this.publishedAt = at;
    this.publishedBy = by;
  }

  /** PUBLISHED back to DRAFT; the last publication stays in the audit trail only. */
  public void reopen() {
    moveTo(PeriodStatus.DRAFT);
    this.publishedAt = null;
    this.publishedBy = null;
  }

  /** PUBLISHED to ARCHIVED, read-only from then on. */
  public void archive() {
    moveTo(PeriodStatus.ARCHIVED);
  }

  private void moveTo(PeriodStatus target) {
    if (!status.canMoveTo(target)) {
      throw new IllegalStateException("Period cannot move from " + status + " to " + target);
    }
    this.status = target;
  }

  public String getName() {
    return name;
  }

  public LocalDate getStartDate() {
    return startDate;
  }

  public LocalDate getEndDate() {
    return endDate;
  }

  public PeriodStatus getStatus() {
    return status;
  }

  public Instant getPublishedAt() {
    return publishedAt;
  }

  public UUID getPublishedBy() {
    return publishedBy;
  }
}
