package com.aerodemo.roster.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.persistence.audit.AuditEventStore;
import com.aerodemo.roster.persistence.audit.AuditEventStore.AuditEventRow;
import com.aerodemo.roster.persistence.audit.AuditEventStore.Filter;
import com.aerodemo.roster.persistence.audit.AuditEventStore.NewAuditEvent;
import com.aerodemo.roster.persistence.idempotency.IdempotencyStore;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import com.aerodemo.roster.testsupport.persistence.PersistenceIntegrationTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** The two JDBC stores: append-only audit (PRD 15.2) and idempotency keys (PRD 15.3). */
@PersistenceIntegrationTest
class JdbcStoresIT {

  private static final Instant T0 = Instant.parse("2027-01-05T03:15:00Z");

  @Autowired AuditEventStore audit;
  @Autowired IdempotencyStore idempotency;
  @Autowired JdbcTemplate jdbc;
  @Autowired DatabaseCleaner cleaner;
  @Autowired TransactionTemplate transactions;

  private UUID userId;

  @BeforeEach
  void clean() {
    cleaner.truncateAll();
    userId =
        jdbc.queryForObject(
            """
            insert into users (username, password_hash, role)
            values ('scheduler9', 'x', 'SCHEDULER') returning id
            """,
            UUID.class);
  }

  private UUID record(String action, UUID entity, UUID period, Instant at) {
    return audit.insert(
        new NewAuditEvent(
            at,
            userId,
            "scheduler9",
            "SCHEDULER",
            action,
            "ASSIGNMENT",
            entity,
            period,
            "{\"slotNo\": 1}",
            null,
            "req-1"));
  }

  @Test
  void auditRowsRoundTripWithJsonDocuments() {
    UUID entity = UUID.randomUUID();
    UUID id = record("ASSIGNMENT_DELETED", entity, null, T0);

    AuditEventRow row = audit.findById(id).orElseThrow();
    assertThat(row.occurredAt()).isEqualTo(T0);
    assertThat(row.actorUserId()).isEqualTo(userId);
    assertThat(row.actorUsername()).isEqualTo("scheduler9");
    assertThat(row.actorRole()).isEqualTo("SCHEDULER");
    assertThat(row.action()).isEqualTo("ASSIGNMENT_DELETED");
    assertThat(row.entityType()).isEqualTo("ASSIGNMENT");
    assertThat(row.entityId()).isEqualTo(entity);
    assertThat(row.beforeJson()).isEqualTo("{\"slotNo\": 1}");
    assertThat(row.afterJson()).isNull();
    assertThat(row.requestId()).isEqualTo("req-1");
    assertThat(audit.findById(UUID.randomUUID())).isEmpty();
  }

  @Test
  void auditSearchFiltersAndOrdersNewestFirst() {
    UUID period = UUID.randomUUID();
    UUID entity = UUID.randomUUID();
    UUID oldest = record("ASSIGNMENT_CREATED", entity, period, T0);
    UUID middle = record("ASSIGNMENT_UPDATED", entity, period, T0.plusSeconds(60));
    UUID newest = record("ASSIGNMENT_DELETED", UUID.randomUUID(), null, T0.plusSeconds(120));

    Page<AuditEventRow> all =
        audit.search(
            new Filter(null, null, null, null, null, null, null, null, null),
            0,
            2,
            Sort.Direction.DESC);
    assertThat(all.getTotalElements()).isEqualTo(3);
    assertThat(all.getContent()).extracting(AuditEventRow::id).containsExactly(newest, middle);
    assertThat(
            audit
                .search(
                    new Filter(null, null, null, null, null, null, null, null, null),
                    0,
                    2,
                    Sort.Direction.ASC)
                .getContent())
        .extracting(AuditEventRow::id)
        .containsExactly(oldest, middle);

    assertThat(
            audit
                .search(
                    new Filter(period, null, null, null, null, null, null, null, null),
                    0,
                    20,
                    Sort.Direction.DESC)
                .getContent())
        .extracting(AuditEventRow::id)
        .containsExactly(middle, oldest);
    assertThat(
            audit
                .search(
                    new Filter(
                        null,
                        "ASSIGNMENT",
                        entity,
                        "scheduler9",
                        "SCHEDULER",
                        "ASSIGNMENT_CREATED",
                        null,
                        null,
                        null),
                    0,
                    20,
                    Sort.Direction.DESC)
                .getContent())
        .extracting(AuditEventRow::id)
        .containsExactly(oldest);
    // since is exclusive; [from, to) for instants.
    assertThat(
            audit
                .search(
                    new Filter(null, null, null, null, null, null, T0, null, null),
                    0,
                    20,
                    Sort.Direction.DESC)
                .getContent())
        .extracting(AuditEventRow::id)
        .containsExactly(newest, middle);
    assertThat(
            audit
                .search(
                    new Filter(null, null, null, null, null, null, null, T0, T0.plusSeconds(120)),
                    0,
                    20,
                    Sort.Direction.DESC)
                .getContent())
        .extracting(AuditEventRow::id)
        .containsExactly(middle, oldest);
    // v1.5.0: the actor role filters too (ADR 0002 butir 89).
    assertThat(
            audit
                .search(
                    new Filter(null, null, null, null, "ADMIN", null, null, null, null),
                    0,
                    20,
                    Sort.Direction.DESC)
                .getTotalElements())
        .isZero();
  }

  @Test
  void firstClaimOwnsTheKeyAndTheResponseIsStored() {
    Boolean claimed =
        transactions.execute(
            s -> {
              boolean owner =
                  idempotency.tryClaim(userId, "key-1", "a".repeat(64), T0, T0.plusSeconds(86400));
              idempotency.complete(userId, "key-1", 201, "{\"id\": \"x\"}");
              return owner;
            });

    assertThat(claimed).isTrue();
    Boolean claimedAgain =
        transactions.execute(
            s -> idempotency.tryClaim(userId, "key-1", "a".repeat(64), T0, T0.plusSeconds(86400)));
    assertThat(claimedAgain).isFalse();
    IdempotencyStore.StoredRequest stored = idempotency.find(userId, "key-1").orElseThrow();
    assertThat(stored.requestHash()).isEqualTo("a".repeat(64));
    assertThat(stored.responseStatus()).isEqualTo(201);
    assertThat(stored.responseBody()).isEqualTo("{\"id\": \"x\"}");
    assertThat(idempotency.find(userId, "other")).isEmpty();
  }

  @Test
  void rolledBackClaimLeavesTheKeyFree() {
    transactions.executeWithoutResult(
        s -> {
          idempotency.tryClaim(userId, "key-2", "b".repeat(64), T0, T0.plusSeconds(86400));
          s.setRollbackOnly();
        });

    assertThat(idempotency.find(userId, "key-2")).isEmpty();
  }

  @Test
  void expiredKeysAreReusableAndCleanedUp() {
    transactions.executeWithoutResult(
        s -> idempotency.tryClaim(userId, "key-3", "c".repeat(64), T0, T0.plusSeconds(60)));

    Instant later = T0.plusSeconds(120);
    Boolean reclaimed =
        transactions.execute(
            s -> idempotency.tryClaim(userId, "key-3", "d".repeat(64), later, later));
    assertThat(reclaimed).isTrue();
    assertThat(idempotency.find(userId, "key-3").orElseThrow().requestHash())
        .isEqualTo("d".repeat(64));

    assertThat(idempotency.deleteExpired(later)).isEqualTo(1);
    assertThat(idempotency.find(userId, "key-3")).isEmpty();
  }
}
