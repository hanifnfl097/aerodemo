package com.aerodemo.roster.api.period;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD 15.1 for publishing: it waits for running roster writes and wins only once. */
class PublishConcurrencyIT extends RosterFixtures {

  @Autowired private PlatformTransactionManager transactions;

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  private MockHttpServletRequestBuilder publish(long version) {
    return as(SCHEDULER, post("/api/v1/roster-periods/" + periodId() + "/publish"))
        .header(HttpHeaders.IF_MATCH, "\"" + version + "\"");
  }

  /**
   * A roster write holds the shared period lock (as every assignment write does) and adds an ERROR.
   * Publishing waits for it and then sees the error.
   */
  @Test
  void publishWaitsForARunningWriteAndSeesItsResult() throws Exception {
    cancelUnfilledPairings();
    long version = versionOf("roster_periods", periodId());
    UUID period = periodId();
    UUID pairing =
        jdbc.queryForObject(
            "select id from pairings where roster_period_id = ? and status = 'ACTIVE'"
                + " order by span_start limit 1",
            UUID.class,
            period);
    UUID captain =
        jdbc.queryForObject(
            """
            select c.id from crew_members c, pairings p
            where p.id = ? and c.position = 'CAPTAIN' and not exists (
              select 1 from assignments a where a.crew_member_id = c.id
                and a.span_start < p.span_end + interval '2 days'
                and a.span_end > p.span_start - interval '2 days')
            order by c.employee_no limit 1
            """,
            UUID.class,
            pairing);
    token(SCHEDULER);
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      Future<?> writer =
          pool.submit(
              () ->
                  new TransactionTemplate(transactions)
                      .executeWithoutResult(
                          tx -> {
                            jdbc.queryForList(
                                "select id from roster_periods where id = ? for share", period);
                            jdbc.update(
                                "insert into assignments (pairing_id, crew_member_id, position,"
                                    + " slot_no, source, span_start, span_end) select id, ?,"
                                    + " 'CAPTAIN', 2, 'MANUAL', span_start, span_end from pairings"
                                    + " where id = ?",
                                captain,
                                pairing);
                            locked.countDown();
                            try {
                              release.await(30, TimeUnit.SECONDS);
                            } catch (InterruptedException e) {
                              Thread.currentThread().interrupt();
                            }
                          }));
      assertThat(locked.await(30, TimeUnit.SECONDS)).isTrue();
      Future<MvcResult> publishing =
          pool.submit(() -> mockMvc.perform(publish(version)).andReturn());

      // Still waiting for the writer's lock.
      try {
        publishing.get(700, TimeUnit.MILLISECONDS);
        throw new AssertionError("publish did not wait for the running write");
      } catch (TimeoutException expected) {
        // waiting, as PRD 15.1 requires
      }
      release.countDown();
      writer.get(30, TimeUnit.SECONDS);
      MvcResult result = publishing.get(30, TimeUnit.SECONDS);

      assertThat(result.getResponse().getStatus()).isEqualTo(422);
      assertThat(JsonPath.<String>read(body(result), "$.code")).isEqualTo("PERIOD_HAS_ERRORS");
      assertThat(
              jdbc.queryForObject(
                  "select status from roster_periods where id = ?", String.class, period))
          .isEqualTo("DRAFT");
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }

  /** Two publishes with the same If-Match: one succeeds, the other is a VERSION_CONFLICT. */
  @Test
  void twoPublishesWithTheSameIfMatch() throws Exception {
    cancelUnfilledPairings();
    long version = versionOf("roster_periods", periodId());
    token(SCHEDULER);
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    List<MvcResult> results = new ArrayList<>();
    try {
      List<Future<MvcResult>> futures = new ArrayList<>();
      for (int i = 0; i < 2; i++) {
        MockHttpServletRequestBuilder request = publish(version);
        futures.add(
            pool.submit(
                () -> {
                  start.await();
                  return mockMvc.perform(request).andReturn();
                }));
      }
      start.countDown();
      for (Future<MvcResult> future : futures) {
        results.add(future.get(60, TimeUnit.SECONDS));
      }
    } finally {
      pool.shutdownNow();
    }

    assertThat(results.stream().map(r -> r.getResponse().getStatus()))
        .containsExactlyInAnyOrder(200, 409);
    MvcResult loser =
        results.stream().filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow();
    assertThat(JsonPath.<String>read(body(loser), "$.code")).isEqualTo("VERSION_CONFLICT");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from audit_events where action = 'PERIOD_PUBLISHED'",
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select count(*) = count(distinct user_id) from notifications", Boolean.class))
        .isTrue();
  }
}
