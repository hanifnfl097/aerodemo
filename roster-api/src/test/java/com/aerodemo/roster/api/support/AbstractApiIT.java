package com.aerodemo.roster.api.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.auth.ratelimit.RateLimitFilter;
import com.aerodemo.roster.persistence.demo.DemoDataSeeder;
import com.aerodemo.roster.testsupport.DatabaseCleaner;
import com.aerodemo.roster.testsupport.PostgresTestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base of the API integration tests: one PostgreSQL container and one Spring context for all
 * subclasses, an empty database re-seeded with the demo data before every test, and the clock reset
 * to {@link MutableClock#START}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({PostgresTestcontainersConfig.class, ApiTestBeans.class})
public abstract class AbstractApiIT {

  /** Value of roster.demo.password in application-test.yml. */
  protected static final String DEMO_PASSWORD = "demo-password-for-tests";

  protected static final String ADMIN = "admin";
  protected static final String SCHEDULER = "scheduler1";

  /** AD-1003, a captain; used as "the crew member asking". */
  protected static final String CREW = "ad-1003";

  @Autowired protected MockMvc mockMvc;
  @Autowired protected JdbcTemplate jdbc;
  @Autowired protected JsonMapper jsonMapper;
  @Autowired protected MutableClock clock;
  @Autowired private DatabaseCleaner cleaner;
  @Autowired private DemoDataSeeder seeder;
  @Autowired private RateLimitFilter rateLimitFilter;

  private final Map<String, String> tokens = new HashMap<>();

  @BeforeEach
  void resetState() {
    cleaner.truncateAll();
    clock.reset();
    rateLimitFilter.reset();
    tokens.clear();
    seedDemoData(seeder);
  }

  /** Seeds the demo data with the context's rule settings; see the override for other limits. */
  protected void seedDemoData(DemoDataSeeder seeder) {
    seeder.seed();
  }

  /** Access token of a demo account, logged in once per test. */
  protected String token(String username) {
    return tokens.computeIfAbsent(username, u -> loginJson(u, DEMO_PASSWORD).read("$.accessToken"));
  }

  /** Drops cached access tokens, e.g. after moving the clock past their 15-minute lifetime. */
  protected void forgetTokens() {
    tokens.clear();
  }

  /** Adds the bearer token of {@code username} to the request. */
  protected MockHttpServletRequestBuilder as(
      String username, MockHttpServletRequestBuilder request) {
    return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(username));
  }

  /** Adds a JSON body. */
  protected MockHttpServletRequestBuilder withJson(
      MockHttpServletRequestBuilder request, Object body) {
    return request
        .contentType(MediaType.APPLICATION_JSON)
        .content(jsonMapper.writeValueAsString(body));
  }

  protected com.jayway.jsonpath.DocumentContext loginJson(String username, String password) {
    try {
      MvcResult result =
          mockMvc
              .perform(
                  withJson(
                      post("/api/v1/auth/login"),
                      Map.of("username", username, "password", password)))
              .andExpect(status().isOk())
              .andReturn();
      return JsonPath.parse(body(result));
    } catch (Exception e) {
      throw new IllegalStateException("Login failed for " + username, e);
    }
  }

  protected static String body(MvcResult result) {
    return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
  }

  protected static <T> T read(MvcResult result, String path) {
    return JsonPath.read(body(result), path);
  }

  /** Version from the ETag header, e.g. {@code "3"} gives 3. */
  protected static long etagVersion(MvcResult result) {
    String etag = result.getResponse().getHeader(HttpHeaders.ETAG);
    return Long.parseLong(etag.replace("\"", ""));
  }

  protected UUID crewId(String employeeNo) {
    return jdbc.queryForObject(
        "select id from crew_members where employee_no = ?", UUID.class, employeeNo);
  }

  protected UUID userId(String username) {
    return jdbc.queryForObject("select id from users where username = ?", UUID.class, username);
  }

  protected UUID airportId(String iata) {
    return jdbc.queryForObject("select id from airports where iata_code = ?", UUID.class, iata);
  }

  protected UUID aircraftTypeId(String code) {
    return jdbc.queryForObject("select id from aircraft_types where code = ?", UUID.class, code);
  }

  protected long versionOf(String table, UUID id) {
    return jdbc.queryForObject("select version from " + table + " where id = ?", Long.class, id);
  }

  /** Id of the seeded period 2027-01. */
  protected UUID periodId() {
    return jdbc.queryForObject("select id from roster_periods where name = '2027-01'", UUID.class);
  }

  protected UUID pairingId(String code) {
    return jdbc.queryForObject("select id from pairings where code = ?", UUID.class, code);
  }

  protected UUID flightId(String flightNo) {
    return jdbc.queryForObject("select id from flights where flight_no = ?", UUID.class, flightNo);
  }

  protected void setPeriodStatus(String status) {
    jdbc.update("update roster_periods set status = ? where name = '2027-01'", status);
  }

  /** Ids of the audit rows written so far, login attempts left out. */
  protected Set<UUID> auditIds() {
    return new HashSet<>(
        jdbc.queryForList(
            "select id from audit_events where action not like 'LOGIN_%'", UUID.class));
  }

  /**
   * PRD 15.2: the write since {@code before} left exactly one audit row, with this action and
   * entity. Returns the row for further checks.
   */
  protected Map<String, Object> assertSingleAudit(Set<UUID> before, String action, UUID entityId) {
    List<Map<String, Object>> rows =
        jdbc
            .queryForList(
                """
                select id, action, entity_type, entity_id, roster_period_id, actor_username,
                       actor_role,
                       before::text as before_json, after::text as after_json, request_id
                from audit_events where action not like 'LOGIN_%'
                """)
            .stream()
            .filter(row -> !before.contains((UUID) row.get("id")))
            .toList();
    assertThat(rows).as("new audit rows").hasSize(1);
    assertThat(rows.getFirst())
        .containsEntry("action", action)
        .containsEntry("entity_id", entityId);
    return rows.getFirst();
  }

  /** {@link #assertSingleAudit(Set, String, UUID)} for a test whose only write is this one. */
  protected Map<String, Object> assertSingleAudit(String action, UUID entityId) {
    return assertSingleAudit(Set.of(), action, entityId);
  }

  /** No audit row was added since {@code before}, e.g. after a rejected write. */
  protected void assertNoNewAudit(Set<UUID> before) {
    assertThat(auditIds()).isEqualTo(before);
  }
}
