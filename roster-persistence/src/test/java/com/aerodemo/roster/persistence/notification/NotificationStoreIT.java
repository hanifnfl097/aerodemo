package com.aerodemo.roster.persistence.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.persistence.demo.DemoDataSeeder;
import com.aerodemo.roster.persistence.notification.NotificationStore.NewNotification;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import com.aerodemo.roster.testsupport.persistence.PersistenceIntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD 18.2: a filled dedup key is stored once; reading and marking stay per user. */
@PersistenceIntegrationTest
class NotificationStoreIT {

  @Autowired NotificationStore store;
  @Autowired DemoDataSeeder seeder;
  @Autowired JdbcTemplate jdbc;
  @Autowired DatabaseCleaner cleaner;
  @Autowired PlatformTransactionManager transactions;

  private UUID alice;
  private UUID bob;

  @BeforeEach
  void seed() {
    cleaner.truncateAll();
    seeder.seed();
    alice = jdbc.queryForObject("select id from users where username = 'ad-1001'", UUID.class);
    bob = jdbc.queryForObject("select id from users where username = 'ad-1002'", UUID.class);
  }

  private int insert(List<NewNotification> notifications) {
    return new TransactionTemplate(transactions).execute(tx -> store.insertAll(notifications));
  }

  private static NewNotification of(UUID user, String title, String dedupKey) {
    return new NewNotification(
        user, NotificationType.ROSTER_PUBLISHED, title, "Isi", "{\"periodId\": \"p\"}", dedupKey);
  }

  @Test
  void dedupKeyIsStoredOnce() {
    assertThat(insert(List.of(of(alice, "A", "PUB:p:1:a"), of(bob, "B", "PUB:p:1:b"))))
        .isEqualTo(2);
    assertThat(insert(List.of(of(alice, "A", "PUB:p:1:a"), of(alice, "C", null)))).isEqualTo(1);
    assertThat(insert(List.of(of(alice, "C", null)))).isEqualTo(1);

    assertThat(store.count(alice, false)).isEqualTo(3);
    assertThat(store.count(bob, false)).isEqualTo(1);
  }

  @Test
  void pagesAndMarksPerUser() {
    insert(List.of(of(alice, "A", null), of(alice, "B", null), of(bob, "C", null)));
    UUID first = store.page(alice, false, 0, 10).getLast().id();

    assertThat(store.page(alice, false, 0, 1)).hasSize(1);
    assertThat(store.page(alice, false, 1, 10)).hasSize(1);
    assertThat(store.page(alice, false, 0, 10).getFirst().payload()).contains("periodId");
    assertThat(store.markRead(first, bob, Instant.parse("2027-01-05T00:00:00Z"))).isFalse();
    assertThat(store.markRead(first, alice, Instant.parse("2027-01-05T00:00:00Z"))).isTrue();
    assertThat(store.markRead(first, alice, Instant.parse("2027-01-06T00:00:00Z"))).isTrue();
    assertThat(store.page(alice, false, 0, 10).getLast().readAt())
        .isEqualTo(Instant.parse("2027-01-05T00:00:00Z"));
    assertThat(store.count(alice, true)).isEqualTo(1);

    assertThat(store.markAllRead(alice, Instant.parse("2027-01-07T00:00:00Z"))).isEqualTo(1);
    assertThat(store.page(alice, true, 0, 10)).isEmpty();
    assertThat(store.count(bob, true)).isEqualTo(1);
  }
}
