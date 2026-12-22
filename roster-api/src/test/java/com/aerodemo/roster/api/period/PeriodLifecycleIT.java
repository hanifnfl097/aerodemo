package com.aerodemo.roster.api.period;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.MutableClock;
import com.aerodemo.roster.api.support.RosterFixtures;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * PRD 16 for roster periods: every legal transition and every illegal one, with roles, If-Match,
 * audit, notifications and the publishing rules of PRD 10.
 */
class PeriodLifecycleIT extends RosterFixtures {

  private static final String REASON = "Koreksi jadwal setelah perubahan armada";

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  private String path(String action) {
    return "/api/v1/roster-periods/" + periodId() + "/" + action;
  }

  private long version() {
    return versionOf("roster_periods", periodId());
  }

  /** The transition request of {@code action} as {@code user}, with the current version. */
  private MockHttpServletRequestBuilder transition(String user, String action) {
    MockHttpServletRequestBuilder request =
        as(user, post(path(action))).header(HttpHeaders.IF_MATCH, "\"" + version() + "\"");
    return action.equals("reopen") ? withJson(request, Map.of("reason", REASON)) : request;
  }

  private static String userFor(String action) {
    return switch (action) {
      case "publish" -> SCHEDULER;
      case "reopen" -> ADMIN;
      default -> SCHEDULER;
    };
  }

  private String statusOfPeriod() {
    return jdbc.queryForObject(
        "select status from roster_periods where id = ?", String.class, periodId());
  }

  @Test
  void publishMovesDraftToPublishedWithAuditAndNotifications() throws Exception {
    cancelUnfilledPairings();
    long version = version();
    Set<UUID> before = auditIds();

    MvcResult result =
        mockMvc
            .perform(transition(SCHEDULER, "publish"))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.ETAG, "\"" + (version + 1) + "\""))
            .andExpect(jsonPath("$.status").value("PUBLISHED"))
            .andExpect(jsonPath("$.publishedAt").value(MutableClock.START.toString()))
            .andExpect(jsonPath("$.publishedBy").value(userId(SCHEDULER).toString()))
            .andReturn();

    assertThat(statusOfPeriod()).isEqualTo("PUBLISHED");
    Map<String, Object> audit = assertSingleAudit(before, "PERIOD_PUBLISHED", periodId());
    assertThat((String) audit.get("before_json")).contains("\"status\": \"DRAFT\"");
    assertThat((String) audit.get("after_json")).contains("\"status\": \"PUBLISHED\"");

    // PRD 18.2: one ROSTER_PUBLISHED per account of a crew member assigned in the period.
    List<UUID> expected =
        jdbc.queryForList(
            """
            select distinct u.id from assignments a
            join pairings p on p.id = a.pairing_id and p.status = 'ACTIVE'
            join users u on u.crew_member_id = a.crew_member_id
            where p.roster_period_id = ?
            """,
            UUID.class,
            periodId());
    assertThat(expected).isNotEmpty();
    List<Map<String, Object>> sent =
        jdbc.queryForList("select user_id, type, title, dedup_key from notifications");
    assertThat(sent).hasSize(expected.size());
    assertThat(sent.stream().map(n -> (UUID) n.get("user_id")))
        .containsExactlyInAnyOrderElementsOf(expected);
    long epoch = MutableClock.START.getEpochSecond();
    for (Map<String, Object> n : sent) {
      assertThat(n).containsEntry("type", "ROSTER_PUBLISHED");
      assertThat((String) n.get("title")).isEqualTo("Roster 2027-01 sudah terbit");
      assertThat((String) n.get("dedup_key"))
          .isEqualTo("PUB:" + periodId() + ":" + epoch + ":" + n.get("user_id"));
    }
    assertThat(etagVersion(result)).isEqualTo(version + 1);
  }

  @Test
  void publishIsRefusedWhileSeatsAreUnfilled() throws Exception {
    Set<UUID> before = auditIds();

    String body =
        body(
            mockMvc
                .perform(transition(SCHEDULER, "publish"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PERIOD_HAS_ERRORS"))
                .andReturn());

    List<String> codes = com.jayway.jsonpath.JsonPath.read(body, "$.violations[*].code");
    assertThat(codes).isNotEmpty().containsOnly("COMPLEMENT_INCOMPLETE");
    assertThat(statusOfPeriod()).isEqualTo("DRAFT");
    assertNoNewAudit(before);
    assertThat(jdbc.queryForObject("select count(*) from notifications", Integer.class)).isZero();
  }

  /** An ERROR blocks publishing even when every seat is filled (PRD 10). */
  @Test
  void publishIsRefusedOnAnError() throws Exception {
    cancelUnfilledPairings();
    UUID pairing =
        jdbc.queryForObject(
            "select id from pairings where roster_period_id = ? and status = 'ACTIVE'"
                + " order by span_start limit 1",
            UUID.class,
            periodId());
    // A second captain on a one-captain aircraft: SLOT_OUT_OF_RANGE, an ERROR.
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
    jdbc.update(
        "insert into assignments (pairing_id, crew_member_id, position, slot_no, source,"
            + " span_start, span_end) select id, ?, 'CAPTAIN', 2, 'MANUAL', span_start, span_end"
            + " from pairings where id = ?",
        captain,
        pairing);

    String body =
        body(
            mockMvc
                .perform(transition(SCHEDULER, "publish"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PERIOD_HAS_ERRORS"))
                .andReturn());

    List<String> severities = com.jayway.jsonpath.JsonPath.read(body, "$.violations[*].severity");
    assertThat(severities).isNotEmpty().containsOnly("ERROR");
    assertThat(statusOfPeriod()).isEqualTo("DRAFT");
  }

  @Test
  void reopenReturnsToDraftAndRecordsTheReason() throws Exception {
    setPeriodStatus("PUBLISHED");
    jdbc.update(
        "update roster_periods set published_at = now(), published_by = ? where id = ?",
        userId(SCHEDULER),
        periodId());
    Set<UUID> before = auditIds();

    mockMvc
        .perform(transition(ADMIN, "reopen"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("DRAFT"))
        .andExpect(jsonPath("$.publishedAt").doesNotExist())
        .andExpect(jsonPath("$.publishedBy").doesNotExist());

    Map<String, Object> audit = assertSingleAudit(before, "PERIOD_REOPENED", periodId());
    assertThat((String) audit.get("after_json")).contains(REASON).contains("\"DRAFT\"");
  }

  @Test
  void archiveMakesAPublishedPeriodReadOnly() throws Exception {
    setPeriodStatus("PUBLISHED");
    Set<UUID> before = auditIds();

    mockMvc
        .perform(transition(ADMIN, "archive"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ARCHIVED"));
    assertSingleAudit(before, "PERIOD_ARCHIVED", periodId());

    mockMvc
        .perform(
            withJson(
                as(SCHEDULER, post("/api/v1/assignments")),
                assignmentBody(pairingId("P2701-T1-1"), crewId("AD-1007"), "FIRST_OFFICER", 1)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PERIOD_NOT_EDITABLE"));
  }

  /** PRD 16: everything outside DRAFT→PUBLISHED, PUBLISHED→DRAFT, PUBLISHED→ARCHIVED. */
  @ParameterizedTest(name = "{0} --{1}--> rejected")
  @CsvSource({
    "DRAFT, reopen",
    "DRAFT, archive",
    "PUBLISHED, publish",
    "ARCHIVED, publish",
    "ARCHIVED, reopen",
    "ARCHIVED, archive"
  })
  void illegalTransitionsAreRejected(String from, String action) throws Exception {
    setPeriodStatus(from);
    Set<UUID> before = auditIds();

    mockMvc
        .perform(transition(userFor(action), action))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("STATE_TRANSITION_INVALID"));

    assertThat(statusOfPeriod()).isEqualTo(from);
    assertNoNewAudit(before);
  }

  @Test
  void rolesFollowTheMatrix() throws Exception {
    cancelUnfilledPairings();
    mockMvc.perform(transition(ADMIN, "publish")).andExpect(status().isForbidden());
    mockMvc.perform(transition(CREW, "publish")).andExpect(status().isForbidden());
    setPeriodStatus("PUBLISHED");
    mockMvc.perform(transition(SCHEDULER, "reopen")).andExpect(status().isForbidden());
    mockMvc.perform(transition(CREW, "reopen")).andExpect(status().isForbidden());
    mockMvc.perform(transition(CREW, "archive")).andExpect(status().isForbidden());
    mockMvc.perform(transition(SCHEDULER, "archive")).andExpect(status().isOk());
  }

  @Test
  void ifMatchIsRequiredAndChecked() throws Exception {
    cancelUnfilledPairings();
    mockMvc
        .perform(as(SCHEDULER, post(path("publish"))))
        .andExpect(status().isPreconditionRequired());
    mockMvc
        .perform(as(SCHEDULER, post(path("publish"))).header(HttpHeaders.IF_MATCH, "\"99\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
        .andExpect(jsonPath("$.currentVersion").value(version()));
    setPeriodStatus("PUBLISHED");
    mockMvc
        .perform(as(SCHEDULER, post(path("archive"))))
        .andExpect(status().isPreconditionRequired());
    mockMvc
        .perform(withJson(as(ADMIN, post(path("reopen"))), Map.of("reason", REASON)))
        .andExpect(status().isPreconditionRequired());
    assertThat(statusOfPeriod()).isEqualTo("PUBLISHED");
  }

  @Test
  void reopenNeedsAReason() throws Exception {
    setPeriodStatus("PUBLISHED");
    for (Map<String, Object> body :
        List.<Map<String, Object>>of(Map.of(), Map.of("reason", "abc"))) {
      mockMvc
          .perform(
              withJson(
                  as(ADMIN, post(path("reopen")))
                      .header(HttpHeaders.IF_MATCH, "\"" + version() + "\""),
                  body))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
          .andExpect(jsonPath("$.details[0].field").value("reason"));
    }
    assertThat(statusOfPeriod()).isEqualTo("PUBLISHED");
  }

  /** PRD 15.3: the same Idempotency-Key replays the stored response and changes nothing more. */
  @Test
  void publishReplaysWithTheSameIdempotencyKey() throws Exception {
    cancelUnfilledPairings();
    long version = version();
    String key = UUID.randomUUID().toString();
    MockHttpServletRequestBuilder first =
        as(SCHEDULER, post(path("publish")))
            .header(HttpHeaders.IF_MATCH, "\"" + version + "\"")
            .header("Idempotency-Key", key);
    String original = body(mockMvc.perform(first).andExpect(status().isOk()).andReturn());
    int notifications = jdbc.queryForObject("select count(*) from notifications", Integer.class);
    Set<UUID> before = auditIds();

    String replay =
        body(
            mockMvc
                .perform(
                    as(SCHEDULER, post(path("publish")))
                        .header(HttpHeaders.IF_MATCH, "\"" + version + "\"")
                        .header("Idempotency-Key", key))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn());

    assertThat(jsonMapper.readTree(replay)).isEqualTo(jsonMapper.readTree(original));
    assertNoNewAudit(before);
    assertThat(jdbc.queryForObject("select count(*) from notifications", Integer.class))
        .isEqualTo(notifications);
  }

  /** Crew see a period once it is published (PRD 13.4). */
  @Test
  void crewSeeThePeriodOnlyOncePublished() throws Exception {
    String detail = "/api/v1/roster-periods/" + periodId();
    mockMvc.perform(as(CREW, get(detail))).andExpect(status().isNotFound());
    cancelUnfilledPairings();
    mockMvc.perform(transition(SCHEDULER, "publish")).andExpect(status().isOk());
    mockMvc.perform(as(CREW, get(detail))).andExpect(status().isOk());
  }
}
