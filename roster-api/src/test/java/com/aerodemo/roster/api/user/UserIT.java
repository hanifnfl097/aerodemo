package com.aerodemo.roster.api.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** PRD 13.1, users endpoints (ADMIN only). */
class UserIT extends AbstractApiIT {

  private ResultActions create(Map<String, Object> body) throws Exception {
    return mockMvc.perform(withJson(as(ADMIN, post("/api/v1/users")), body));
  }

  private ResultActions update(UUID id, String ifMatch, Map<String, Object> body) throws Exception {
    var call = withJson(as(ADMIN, patch("/api/v1/users/" + id)), body);
    if (ifMatch != null) {
      call.header(HttpHeaders.IF_MATCH, ifMatch);
    }
    return mockMvc.perform(call);
  }

  private static Map<String, Object> user(String username, String role, UUID crewMemberId) {
    Map<String, Object> body = new HashMap<>();
    body.put("username", username);
    body.put("password", "long-enough-pass");
    body.put("role", role);
    body.put("crewMemberId", crewMemberId);
    return body;
  }

  @Test
  void listsUsersPagedAndFiltered() throws Exception {
    mockMvc
        .perform(as(ADMIN, get("/api/v1/users?role=SCHEDULER&enabled=true")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(2))
        .andExpect(jsonPath("$.content[0].username").value("scheduler1"))
        .andExpect(jsonPath("$.page.totalElements").value(2))
        .andExpect(jsonPath("$.page.size").value(20));

    mockMvc
        .perform(as(ADMIN, get("/api/v1/users?page=1&size=10&sort=username,desc")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page.number").value(1))
        .andExpect(jsonPath("$.page.totalElements").value(DemoDataConstants.USERS))
        .andExpect(jsonPath("$.page.totalPages").value((DemoDataConstants.USERS + 9) / 10));
  }

  @Test
  void pagingLimitsAreEnforced() throws Exception {
    mockMvc
        .perform(as(ADMIN, get("/api/v1/users?size=201")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.details[0].field").value("size"));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/users?sort=passwordHash,asc")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("sort"));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/users?sort=username,sideways")))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(as(ADMIN, get("/api/v1/users?role=PILOT")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void createsAUserWithLowerCaseUsername() throws Exception {
    MvcResult result =
        create(user("Scheduler3", "SCHEDULER", null))
            .andExpect(status().isCreated())
            .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
            .andExpect(jsonPath("$.username").value("scheduler3"))
            .andExpect(jsonPath("$.role").value("SCHEDULER"))
            .andExpect(jsonPath("$.enabled").value(true))
            .andExpect(jsonPath("$.version").value(0))
            .andReturn();
    String id = read(result, "$.id");
    assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION))
        .endsWith("/api/v1/users/" + id);

    loginJson("scheduler3", "long-enough-pass");
  }

  @Test
  void createsACrewAccountLinkedToACrewMember() throws Exception {
    UUID crew = crewId("AD-1005");
    jdbc.update("delete from refresh_tokens");
    jdbc.update("delete from users where crew_member_id = ?", crew);

    create(user("ad-1005", "CREW", crew))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.crewMemberId").value(crew.toString()));
  }

  @Test
  void rejectsInvalidCrewLinks() throws Exception {
    create(user("crew-x", "CREW", null))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("crewMemberId"))
        .andExpect(jsonPath("$.details[0].issue").value("wajib diisi untuk peran CREW"));
    create(user("admin-x", "ADMIN", crewId("AD-1001")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("crewMemberId"));
    create(user("crew-y", "CREW", crewId("AD-1001")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].issue").value("kru ini sudah punya akun"));
    create(user("crew-z", "CREW", UUID.randomUUID()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].issue").value("kru tidak ditemukan"));
  }

  @Test
  void rejectsDuplicateUsername() throws Exception {
    create(user("SCHEDULER1", "SCHEDULER", null))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
  }

  @Test
  void rejectsShortPasswordWithDetails() throws Exception {
    Map<String, Object> body = user("scheduler3", "SCHEDULER", null);
    body.put("password", "short");

    create(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.details[0].field").value("password"))
        .andExpect(jsonPath("$.details[0].issue").value("panjang harus antara 10 dan 128"));
  }

  @Test
  void getReturnsUserWithETagOr404() throws Exception {
    mockMvc
        .perform(as(ADMIN, get("/api/v1/users/" + userId(SCHEDULER))))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"0\""))
        .andExpect(jsonPath("$.username").value(SCHEDULER));
    mockMvc
        .perform(as(ADMIN, get("/api/v1/users/" + UUID.randomUUID())))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void patchRequiresIfMatch() throws Exception {
    update(userId(SCHEDULER), null, Map.of("enabled", false))
        .andExpect(status().isPreconditionRequired())
        .andExpect(jsonPath("$.code").value("PRECONDITION_REQUIRED"));
    update(userId(SCHEDULER), "abc", Map.of("enabled", false))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.details[0].field").value("If-Match"));
  }

  @Test
  void patchWithStaleVersionConflicts() throws Exception {
    update(userId(SCHEDULER), "\"7\"", Map.of("enabled", false))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
        .andExpect(jsonPath("$.currentVersion").value(0));
  }

  @Test
  void patchChangesRoleAndBumpsVersion() throws Exception {
    UUID id = userId("scheduler2");

    update(id, "\"0\"", Map.of("role", "ADMIN"))
        .andExpect(status().isOk())
        .andExpect(header().string(HttpHeaders.ETAG, "\"1\""))
        .andExpect(jsonPath("$.role").value("ADMIN"))
        .andExpect(jsonPath("$.version").value(1));

    update(id, "\"0\"", Map.of("role", "SCHEDULER")).andExpect(status().isConflict());
  }

  @Test
  void changingCrewRoleToStaffRemovesTheLink() throws Exception {
    update(userId("ad-1020"), "\"0\"", Map.of("role", "SCHEDULER"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.crewMemberId").doesNotExist());
  }

  @Test
  void emptyPatchIsRejected() throws Exception {
    update(userId(SCHEDULER), "\"0\"", Map.of())
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  void passwordChangeRevokesSessionsAndNewPasswordWorks() throws Exception {
    String refresh = loginJson(SCHEDULER, DEMO_PASSWORD).read("$.refreshToken");

    update(userId(SCHEDULER), "\"0\"", Map.of("password", "brand-new-password"))
        .andExpect(status().isOk());

    mockMvc
        .perform(withJson(post("/api/v1/auth/refresh"), Map.of("refreshToken", refresh)))
        .andExpect(status().isUnauthorized());
    loginJson(SCHEDULER, "brand-new-password");
  }

  @Test
  void disablingRevokesSessions() throws Exception {
    String refresh = loginJson(SCHEDULER, DEMO_PASSWORD).read("$.refreshToken");

    update(userId(SCHEDULER), "\"0\"", Map.of("enabled", false))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(false));

    mockMvc
        .perform(withJson(post("/api/v1/auth/refresh"), Map.of("refreshToken", refresh)))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(as(ADMIN, get("/api/v1/users?enabled=false")))
        .andExpect(jsonPath("$.content[*].enabled", everyItem(is(false))));
  }
}
