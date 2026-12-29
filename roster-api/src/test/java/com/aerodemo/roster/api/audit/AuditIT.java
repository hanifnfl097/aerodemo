package com.aerodemo.roster.api.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 13.7 and 15.2: reading the audit trail; logins and token reuse are recorded. */
class AuditIT extends RosterFixtures {

  @Test
  void listIsNewestFirstWithFiltersAndDetailCarriesDocuments() throws Exception {
    UUID first =
        UUID.fromString(read(assign(pairingId("P2701-T1-1"), "AD-1003", "CAPTAIN", 1), "$.id"));
    clock.advance(Duration.ofMinutes(5));
    UUID second =
        UUID.fromString(read(assign(pairingId("P2701-T1-2"), "AD-1003", "CAPTAIN", 1), "$.id"));

    mockMvc
        .perform(as(ADMIN, get("/api/v1/audit-events?periodId=" + periodId())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page.totalElements").value(2))
        .andExpect(jsonPath("$.content[0].entityId").value(second.toString()))
        .andExpect(jsonPath("$.content[1].entityId").value(first.toString()))
        .andExpect(jsonPath("$.content[0].actorUsername").value(SCHEDULER))
        .andExpect(jsonPath("$.content[0].requestId").isNotEmpty())
        .andExpect(jsonPath("$.content[0].after").doesNotExist());
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/audit-events?entityType=ASSIGNMENT&entityId=" + first)))
        .andExpect(jsonPath("$.page.totalElements").value(1));
    mockMvc
        .perform(
            as(SCHEDULER, get("/api/v1/audit-events?since=" + clock.instant().minusSeconds(1))))
        .andExpect(
            jsonPath("$.content[?(@.action == 'ASSIGNMENT_CREATED')].entityId")
                .value(org.hamcrest.Matchers.contains(second.toString())));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/audit-events?actor=nobody")))
        .andExpect(jsonPath("$.page.totalElements").value(0));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/audit-events?action=NOPE")))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/audit-events?sort=action,asc")))
        .andExpect(status().isBadRequest());

    UUID eventId =
        jdbc.queryForObject("select id from audit_events where entity_id = ?", UUID.class, second);
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/audit-events/" + eventId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.action").value("ASSIGNMENT_CREATED"))
        .andExpect(jsonPath("$.after.crewMemberId").value(crewId("AD-1003").toString()))
        .andExpect(jsonPath("$.before").doesNotExist());
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/audit-events/" + UUID.randomUUID())))
        .andExpect(status().isNotFound());
  }

  /** v1.2.0 (ADR 0002 butir 85): sort accepts occurredAt in both directions, nothing else. */
  @Test
  void listSortsByOccurredAtOnly() throws Exception {
    UUID first =
        UUID.fromString(read(assign(pairingId("P2701-T1-1"), "AD-1003", "CAPTAIN", 1), "$.id"));
    clock.advance(Duration.ofMinutes(5));
    UUID second =
        UUID.fromString(read(assign(pairingId("P2701-T1-2"), "AD-1003", "CAPTAIN", 1), "$.id"));
    String base = "/api/v1/audit-events?periodId=" + periodId();

    mockMvc
        .perform(as(SCHEDULER, get(base + "&sort=occurredAt,asc")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].entityId").value(first.toString()))
        .andExpect(jsonPath("$.content[1].entityId").value(second.toString()));
    for (String sort : new String[] {"&sort=occurredAt,desc", "&sort=occurredAt", ""}) {
      mockMvc
          .perform(as(SCHEDULER, get(base + sort)))
          .andExpect(status().isOk())
          .andExpect(
              jsonPath("$.content[0].entityId")
                  .value(sort.equals("&sort=occurredAt") ? first.toString() : second.toString()));
    }
    for (String sort : new String[] {"action", "occurredAt,up", "id,desc"}) {
      mockMvc
          .perform(as(SCHEDULER, get(base + "&sort=" + sort)))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.details[0].field").value("sort"));
    }
  }

  @Test
  void requestIdOfTheWriteIsRecorded() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                withJson(
                        as(SCHEDULER, post("/api/v1/assignments")),
                        assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1003"), "CAPTAIN", 1))
                    .header("X-Request-Id", "trace-123"))
            .andExpect(status().isCreated())
            .andReturn();
    assertThat(assertSingleAudit("ASSIGNMENT_CREATED", UUID.fromString(read(result, "$.id"))))
        .containsEntry("request_id", "trace-123");
  }

  @Test
  void loginsAreAuditedForKnownUsersOnly() throws Exception {
    token(SCHEDULER);
    mockMvc
        .perform(
            withJson(
                post("/api/v1/auth/login"), Map.of("username", ADMIN, "password", "wrong-one")))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            withJson(
                post("/api/v1/auth/login"), Map.of("username", "ghost", "password", "wrong-one")))
        .andExpect(status().isUnauthorized());

    assertThat(
            jdbc.queryForMap(
                "select actor_user_id, actor_username, actor_role, entity_type, entity_id"
                    + " from audit_events where action = 'LOGIN_SUCCEEDED'"))
        .containsEntry("actor_user_id", userId(SCHEDULER))
        .containsEntry("actor_role", "SCHEDULER")
        .containsEntry("actor_username", SCHEDULER)
        .containsEntry("entity_type", "USER")
        .containsEntry("entity_id", userId(SCHEDULER));
    Map<String, Object> failed =
        jdbc.queryForMap(
            "select actor_user_id, actor_username, actor_role, entity_id,"
                + " after::text as after_json"
                + " from audit_events where action = 'LOGIN_FAILED'");
    assertThat(failed)
        .containsEntry("actor_user_id", null)
        .containsEntry("actor_username", ADMIN)
        // The account is known even though the attempt failed, so its role is too (butir 89).
        .containsEntry("actor_role", "ADMIN")
        .containsEntry("entity_id", userId(ADMIN));
    assertThat((String) failed.get("after_json")).contains("BAD_PASSWORD");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from audit_events where action = 'LOGIN_FAILED'", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void reusedRefreshTokenIsAudited() throws Exception {
    String refresh = loginJson(CREW, DEMO_PASSWORD).read("$.refreshToken");
    mockMvc
        .perform(withJson(post("/api/v1/auth/refresh"), Map.of("refreshToken", refresh)))
        .andExpect(status().isOk());
    mockMvc
        .perform(withJson(post("/api/v1/auth/refresh"), Map.of("refreshToken", refresh)))
        .andExpect(status().isUnauthorized());

    // Recorded without an actor, so without a role (butir 89).
    assertThat(assertSingleAudit("REFRESH_TOKEN_REUSED", userId(CREW)))
        .containsEntry("actor_role", null);
  }

  /**
   * v1.5.0 (ADR 0002 butir 89): the actor's role is copied when the event is recorded, so a later
   * role change does not rewrite history; it can be filtered on, and older rows have none.
   */
  @Test
  void actorRoleIsCopiedWhenRecordedAndCanBeFiltered() throws Exception {
    UUID assignment =
        UUID.fromString(read(assign(pairingId("P2701-T1-1"), "AD-1003", "CAPTAIN", 1), "$.id"));
    token(ADMIN);
    UUID eventId =
        jdbc.queryForObject(
            "select id from audit_events where entity_id = ?", UUID.class, assignment);
    UUID legacy =
        jdbc.queryForObject(
            """
            insert into audit_events (actor_username, action, entity_type, entity_id)
            values ('scheduler2', 'PERIOD_CREATED', 'ROSTER_PERIOD', gen_random_uuid())
            returning id
            """,
            UUID.class);

    // An admin later changes the scheduler's role; the event keeps the role it was taken under.
    jdbc.update("update users set role = 'ADMIN' where username = ?", SCHEDULER);
    mockMvc
        .perform(as(ADMIN, get("/api/v1/audit-events/" + eventId)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.actorUsername").value(SCHEDULER))
        .andExpect(jsonPath("$.actorRole").value("SCHEDULER"));

    mockMvc
        .perform(as(ADMIN, get("/api/v1/audit-events?actorRole=SCHEDULER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].actorRole").value(everyItem(is("SCHEDULER"))))
        .andExpect(jsonPath("$.content[*].entityId").value(hasItem(assignment.toString())));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/audit-events?actorRole=ADMIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[*].actorRole").value(everyItem(is("ADMIN"))))
        .andExpect(jsonPath("$.content[*].action").value(hasItem("LOGIN_SUCCEEDED")))
        .andExpect(jsonPath("$.content[*].entityId").value(not(hasItem(assignment.toString()))));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/audit-events?actorRole=PILOT")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

    // Rows recorded before v1.5.0 have no role; the field is left out.
    mockMvc
        .perform(as(ADMIN, get("/api/v1/audit-events/" + legacy)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.actorUsername").value("scheduler2"))
        .andExpect(jsonPath("$.actorRole").doesNotExist());
  }

  /** PRD 8: the table is append-only for the application too. */
  @Test
  void auditRowsCannotBeChanged() throws Exception {
    assign(pairingId("P2701-T1-1"), "AD-1003", "CAPTAIN", 1);
    assertThatThrownBy(() -> jdbc.update("update audit_events set action = 'X'"))
        .hasMessageContaining("append-only");
    assertThatThrownBy(() -> jdbc.update("delete from audit_events"))
        .hasMessageContaining("append-only");
  }
}
