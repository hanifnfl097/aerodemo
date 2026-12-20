package com.aerodemo.roster.api.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.MutableClock;
import com.aerodemo.roster.api.support.RosterFixtures;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 15.3 on POST /assignments. */
class IdempotencyIT extends RosterFixtures {

  private MvcResult send(String key, Map<String, Object> body) throws Exception {
    return mockMvc
        .perform(
            withJson(as(SCHEDULER, post("/api/v1/assignments")), body)
                .header("Idempotency-Key", key))
        .andReturn();
  }

  private int assignmentCount() {
    return jdbc.queryForObject("select count(*) from assignments", Integer.class);
  }

  @Test
  void repeatReplaysTheStoredResponse() throws Exception {
    Map<String, Object> body =
        assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1003"), "CAPTAIN", 1);
    MvcResult first = send("key-1", body);
    assertThat(first.getResponse().getStatus()).isEqualTo(201);
    assertThat(first.getResponse().getHeader("Idempotent-Replayed")).isNull();

    MvcResult second = send("key-1", body);
    assertThat(second.getResponse().getStatus()).isEqualTo(201);
    assertThat(second.getResponse().getHeader("Idempotent-Replayed")).isEqualTo("true");
    assertThat(second.getResponse().getHeader("ETag")).isEqualTo("\"0\"");
    assertThat(jsonMapper.readTree(body(second))).isEqualTo(jsonMapper.readTree(body(first)));
    assertThat(assignmentCount()).isEqualTo(1);
    assertThat(auditIds()).hasSize(1);
  }

  @Test
  void sameKeyWithADifferentBodyIs422() throws Exception {
    send("key-1", assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1003"), "CAPTAIN", 1));
    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, post("/api/v1/assignments")),
                    assignmentBody(pairingId("P2701-T1-2"), crewId("AD-1003"), "CAPTAIN", 1))
                .header("Idempotency-Key", "key-1"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    assertThat(assignmentCount()).isEqualTo(1);
  }

  /** Item 5: a 4xx is not stored, so the same key works once the request is fixed. */
  @Test
  void failedRequestLeavesTheKeyFree() throws Exception {
    UUID pairing = pairingId("P2701-T1-1");
    MvcResult bad = send("key-1", assignmentBody(pairing, crewId("AD-1003"), "CAPTAIN", 2));
    assertThat(bad.getResponse().getStatus()).isEqualTo(400);
    assertThat(jdbc.queryForObject("select count(*) from idempotency_keys", Integer.class))
        .isZero();

    MvcResult fixed = send("key-1", assignmentBody(pairing, crewId("AD-1003"), "CAPTAIN", 1));
    assertThat(fixed.getResponse().getStatus()).isEqualTo(201);
    assertThat(fixed.getResponse().getHeader("Idempotent-Replayed")).isNull();
  }

  @Test
  void keysAreScopedPerUserAndExpire() throws Exception {
    Map<String, Object> body =
        assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1003"), "CAPTAIN", 1);
    send("key-1", body);
    assertThat(
            jdbc.queryForObject(
                "select expires_at from idempotency_keys", java.sql.Timestamp.class))
        .isEqualTo(java.sql.Timestamp.from(MutableClock.START.plus(Duration.ofHours(24))));

    clock.advance(Duration.ofHours(25));
    forgetTokens();
    MvcResult afterExpiry = send("key-1", body);
    // The old response is gone: the request runs again and meets the taken slot.
    assertThat(afterExpiry.getResponse().getStatus()).isEqualTo(409);
  }

  @Test
  void overlongKeyIsRejected() throws Exception {
    mockMvc
        .perform(
            withJson(
                    as(SCHEDULER, post("/api/v1/assignments")),
                    assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1003"), "CAPTAIN", 1))
                .header("Idempotency-Key", "k".repeat(81)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("Idempotency-Key"))
        .andExpect(header().doesNotExist("Idempotent-Replayed"));
  }

  /** Item 4: twins at the same moment give one assignment and two identical responses. */
  @Test
  void concurrentTwinsCreateOneAssignment() throws Exception {
    Map<String, Object> body =
        assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1003"), "CAPTAIN", 1);
    token(SCHEDULER);
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      List<Future<MvcResult>> futures = new ArrayList<>();
      for (int i = 0; i < 2; i++) {
        Callable<MvcResult> call =
            () -> {
              start.await();
              return send("twin", body);
            };
        futures.add(pool.submit(call));
      }
      start.countDown();
      MvcResult a = futures.get(0).get();
      MvcResult b = futures.get(1).get();
      assertThat(a.getResponse().getStatus()).isEqualTo(201);
      assertThat(b.getResponse().getStatus()).isEqualTo(201);
      assertThat(jsonMapper.readTree(body(a))).isEqualTo(jsonMapper.readTree(body(b)));
      assertThat(
              List.of(
                  String.valueOf(a.getResponse().getHeader("Idempotent-Replayed")),
                  String.valueOf(b.getResponse().getHeader("Idempotent-Replayed"))))
          .containsExactlyInAnyOrder("true", "null");
    } finally {
      pool.shutdownNow();
    }
    assertThat(assignmentCount()).isEqualTo(1);
  }
}
