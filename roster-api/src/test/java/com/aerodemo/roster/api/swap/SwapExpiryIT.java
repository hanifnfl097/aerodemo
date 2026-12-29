package com.aerodemo.roster.api.swap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.job.ScheduledJobs;
import com.aerodemo.roster.api.support.RosterFixtures;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/** PRD 18.3 swap-expiry: open requests expire exactly at {@code expires_at}. */
class SwapExpiryIT extends RosterFixtures {

  private static final String PATH = "/api/v1/swap-requests";
  private static final String TARGET = "ad-1001";

  @Autowired ScheduledJobs jobs;

  private UUID openSwap(String pairing) throws Exception {
    UUID assignment =
        UUID.fromString(read(assign(pairingId(pairing), "AD-1003", "CAPTAIN", 1), "$.id"));
    setPeriodStatus("PUBLISHED");
    return UUID.fromString(
        read(
            mockMvc
                .perform(
                    withJson(
                        as(CREW, post(PATH)),
                        Map.of(
                            "requesterAssignmentId",
                            assignment,
                            "targetCrewMemberId",
                            crewId("AD-1001"))))
                .andExpect(status().isCreated())
                .andReturn(),
            "$.id"));
  }

  private Instant expiresAt(UUID id) {
    return jdbc.queryForObject(
        "select expires_at from swap_requests where id = ?", Instant.class, id);
  }

  private String statusOf(UUID id) {
    return jdbc.queryForObject("select status from swap_requests where id = ?", String.class, id);
  }

  @Test
  void anOpenRequestExpiresAtItsDeadline() throws Exception {
    UUID id = openSwap("P2701-T1-5");
    Instant deadline = expiresAt(id);

    clock.set(deadline.minusSeconds(1));
    assertThat(jobs.expireSwaps()).contains(0);
    assertThat(statusOf(id)).isEqualTo("PENDING_PEER");

    clock.set(deadline);
    Set<UUID> before = auditIds();
    assertThat(jobs.expireSwaps()).contains(1);

    assertThat(statusOf(id)).isEqualTo("EXPIRED");
    Map<String, Object> audit = assertSingleAudit(before, "SWAP_EXPIRED", id);
    assertThat(audit).containsEntry("actor_username", "system");
    // A system actor has no role (ADR 0002 butir 89).
    assertThat(audit).containsEntry("actor_role", null);
    for (String user : List.of(CREW, TARGET)) {
      assertThat(notificationsOf(user))
          .anySatisfy(
              n -> {
                assertThat(n).containsEntry("type", "SWAP_DECIDED");
                assertThat((String) n.get("body")).contains("kedaluwarsa");
              });
    }
    // A second run finds nothing more.
    assertThat(jobs.expireSwaps()).contains(0);
  }

  @Test
  void aRequestWaitingForTheSchedulerExpiresToo() throws Exception {
    UUID id = openSwap("P2701-T1-5");
    mockMvc
        .perform(
            as(TARGET, post(PATH + "/" + id + "/accept")).header(HttpHeaders.IF_MATCH, "\"0\""))
        .andExpect(status().isOk());

    clock.set(expiresAt(id).plus(Duration.ofMinutes(5)));
    forgetTokens();
    // Past the deadline the request can no longer be decided, even before the job ran.
    mockMvc
        .perform(
            as(SCHEDULER, post(PATH + "/" + id + "/approve")).header(HttpHeaders.IF_MATCH, "\"1\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));

    assertThat(jobs.expireSwaps()).contains(1);
    assertThat(statusOf(id)).isEqualTo("EXPIRED");
  }
}
