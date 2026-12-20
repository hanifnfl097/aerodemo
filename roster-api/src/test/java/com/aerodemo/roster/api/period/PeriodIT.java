package com.aerodemo.roster.api.period;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 13.4: roster periods (publish, reopen and archive arrive in M4). */
class PeriodIT extends AbstractApiIT {

  @Test
  void staffListTheSeededDraftPeriod() throws Exception {
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/roster-periods")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.content[0].name").value("2027-01"))
        .andExpect(jsonPath("$.content[0].status").value("DRAFT"))
        .andExpect(jsonPath("$.content[0].startDate").value("2027-01-01"));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/roster-periods?status=PUBLISHED")))
        .andExpect(jsonPath("$.page.totalElements").value(0));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/roster-periods/" + periodId())))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"0\""));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/roster-periods/" + UUID.randomUUID())))
        .andExpect(status().isNotFound());
  }

  @Test
  void schedulerCreatesDraftPeriodWithOneAuditRow() throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                withJson(
                    as(SCHEDULER, post("/api/v1/roster-periods")),
                    Map.of("name", "2027-02", "startDate", "2027-02-01", "endDate", "2027-02-28")))
            .andExpect(status().isCreated())
            .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
            .andExpect(header().exists(HttpHeaders.LOCATION))
            .andExpect(jsonPath("$.status").value("DRAFT"))
            .andReturn();

    UUID id = UUID.fromString(read(result, "$.id"));
    Map<String, Object> audit = assertSingleAudit("PERIOD_CREATED", id);
    assertThat(audit)
        .containsEntry("entity_type", "ROSTER_PERIOD")
        .containsEntry("roster_period_id", id)
        .containsEntry("actor_username", SCHEDULER)
        .containsEntry("before_json", null);
    assertThat((String) audit.get("after_json")).contains("\"name\": \"2027-02\"");
  }

  @Test
  void overlappingOrDuplicatePeriodsConflict() throws Exception {
    mockMvc
        .perform(
            withJson(
                as(ADMIN, post("/api/v1/roster-periods")),
                Map.of("name", "2027-01b", "startDate", "2027-01-31", "endDate", "2027-02-27")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    mockMvc
        .perform(
            withJson(
                as(ADMIN, post("/api/v1/roster-periods")),
                Map.of("name", "2027-01", "startDate", "2027-03-01", "endDate", "2027-03-31")))
        .andExpect(status().isConflict());
    assertThat(auditIds()).isEmpty();
  }

  @Test
  void invalidPeriodsAreRejected() throws Exception {
    mockMvc
        .perform(
            withJson(
                as(ADMIN, post("/api/v1/roster-periods")),
                Map.of("name", "2027-02", "startDate", "2027-02-28", "endDate", "2027-02-01")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.details[0].field").value("endDate"));
    mockMvc
        .perform(withJson(as(ADMIN, post("/api/v1/roster-periods")), Map.of("name", " ")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details.length()").value(3));
  }
}
