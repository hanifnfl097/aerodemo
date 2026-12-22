package com.aerodemo.roster.api.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import com.jayway.jsonpath.DocumentContext;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

/** PRD 13.1 and 14: login, lockout, refresh rotation, logout, me. */
class AuthIT extends AbstractApiIT {

  private ResultActions login(String username, String password) throws Exception {
    return mockMvc.perform(
        withJson(post("/api/v1/auth/login"), Map.of("username", username, "password", password)));
  }

  private ResultActions refresh(String refreshToken) throws Exception {
    return mockMvc.perform(
        withJson(post("/api/v1/auth/refresh"), Map.of("refreshToken", refreshToken)));
  }

  @Test
  void loginReturnsTokensAndProfile() throws Exception {
    login(CREW, DEMO_PASSWORD)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").isString())
        .andExpect(jsonPath("$.refreshToken").isString())
        .andExpect(jsonPath("$.expiresInSeconds").value(900))
        .andExpect(jsonPath("$.user.username").value(CREW))
        .andExpect(jsonPath("$.user.role").value("CREW"))
        .andExpect(jsonPath("$.user.crewMemberId").value(crewId("AD-1003").toString()))
        .andExpect(
            header()
                .string(
                    HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")));
  }

  @Test
  void usernameIsCaseInsensitive() throws Exception {
    login("ADMIN", DEMO_PASSWORD).andExpect(status().isOk());
  }

  @Test
  void meReturnsTheCaller() throws Exception {
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/auth/me")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(userId(SCHEDULER).toString()))
        .andExpect(jsonPath("$.username").value(SCHEDULER))
        .andExpect(jsonPath("$.role").value("SCHEDULER"))
        .andExpect(jsonPath("$.crewMemberId").doesNotExist());
  }

  @Test
  void wrongPasswordAndUnknownUserGetTheSameAnswer() throws Exception {
    String wrongPassword =
        body(
            login(ADMIN, "wrong-password-123")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn());
    String unknownUser =
        body(
            login("nobody", "wrong-password-123")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn());

    assertThat(com.jayway.jsonpath.JsonPath.<String>read(wrongPassword, "$.message"))
        .isEqualTo(com.jayway.jsonpath.JsonPath.<String>read(unknownUser, "$.message"));
  }

  @Test
  void fiveFailuresLockTheAccountForFifteenMinutesEvenWithTheRightPassword() throws Exception {
    for (int i = 0; i < 5; i++) {
      login(SCHEDULER, "wrong-password-123").andExpect(status().isUnauthorized());
    }

    login(SCHEDULER, DEMO_PASSWORD)
        .andExpect(status().isLocked())
        .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

    clock.advance(Duration.ofMinutes(14));
    login(SCHEDULER, DEMO_PASSWORD).andExpect(status().isLocked());

    clock.advance(Duration.ofMinutes(1));
    login(SCHEDULER, DEMO_PASSWORD).andExpect(status().isOk());
    assertThat(
            jdbc.queryForMap(
                "select failed_login_count, locked_until from users where username = ?", SCHEDULER))
        .containsEntry("failed_login_count", 0)
        .containsEntry("locked_until", null);
  }

  @Test
  void successfulLoginResetsTheFailureCount() throws Exception {
    for (int i = 0; i < 4; i++) {
      login(SCHEDULER, "wrong-password-123").andExpect(status().isUnauthorized());
    }
    login(SCHEDULER, DEMO_PASSWORD).andExpect(status().isOk());
    for (int i = 0; i < 4; i++) {
      login(SCHEDULER, "wrong-password-123").andExpect(status().isUnauthorized());
    }

    login(SCHEDULER, DEMO_PASSWORD).andExpect(status().isOk());
  }

  @Test
  void disabledAccountCannotLogIn() throws Exception {
    jdbc.update("update users set enabled = false where username = ?", SCHEDULER);

    login(SCHEDULER, DEMO_PASSWORD)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
  }

  @Test
  void refreshRotatesTheTokenPair() throws Exception {
    DocumentContext first = loginJson(CREW, DEMO_PASSWORD);
    String oldRefresh = first.read("$.refreshToken");

    String body =
        body(
            refresh(oldRefresh)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value(CREW))
                .andReturn());
    String newRefresh = com.jayway.jsonpath.JsonPath.read(body, "$.refreshToken");
    String newAccess = com.jayway.jsonpath.JsonPath.read(body, "$.accessToken");

    assertThat(newRefresh).isNotEqualTo(oldRefresh);
    mockMvc
        .perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + newAccess))
        .andExpect(status().isOk());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from refresh_tokens where revoked_at is not null and replaced_by_id is not null",
                Integer.class))
        .isEqualTo(1);
  }

  @Test
  void reusingARotatedRefreshTokenRevokesTheWholeChain() throws Exception {
    String oldRefresh = loginJson(CREW, DEMO_PASSWORD).read("$.refreshToken");
    String otherSession = loginJson(CREW, DEMO_PASSWORD).read("$.refreshToken");
    String newRefresh =
        com.jayway.jsonpath.JsonPath.read(
            body(refresh(oldRefresh).andExpect(status().isOk()).andReturn()), "$.refreshToken");

    refresh(oldRefresh)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

    refresh(newRefresh).andExpect(status().isUnauthorized());
    refresh(otherSession).andExpect(status().isUnauthorized());
  }

  @Test
  void refreshTokenExpiresAfterSevenDays() throws Exception {
    String refreshToken = loginJson(CREW, DEMO_PASSWORD).read("$.refreshToken");

    clock.advance(Duration.ofDays(7));

    refresh(refreshToken).andExpect(status().isUnauthorized());
  }

  @Test
  void unknownRefreshTokenIsRejected() throws Exception {
    refresh("not-a-token").andExpect(status().isUnauthorized());
  }

  @Test
  void logoutRevokesOnlyTheCallersToken() throws Exception {
    String crewRefresh = loginJson(CREW, DEMO_PASSWORD).read("$.refreshToken");
    String schedulerRefresh = loginJson(SCHEDULER, DEMO_PASSWORD).read("$.refreshToken");

    mockMvc
        .perform(
            withJson(
                as(CREW, post("/api/v1/auth/logout")), Map.of("refreshToken", schedulerRefresh)))
        .andExpect(status().isNoContent());
    refresh(schedulerRefresh).andExpect(status().isOk());

    mockMvc
        .perform(
            withJson(as(CREW, post("/api/v1/auth/logout")), Map.of("refreshToken", crewRefresh)))
        .andExpect(status().isNoContent());
    refresh(crewRefresh).andExpect(status().isUnauthorized());
  }

  @Test
  void accessTokenExpiresAfterFifteenMinutes() throws Exception {
    String accessToken = token(CREW);

    // exp is the last valid instant: valid at exactly 15 minutes, rejected one second later.
    clock.advance(Duration.ofMinutes(15));
    mockMvc
        .perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
        .andExpect(status().isOk());

    clock.advance(Duration.ofSeconds(1));
    mockMvc
        .perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void invalidLoginBodyIsAValidationError() throws Exception {
    mockMvc
        .perform(withJson(post("/api/v1/auth/login"), Map.of("username", "")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(
            jsonPath("$.details[*].field")
                .value(org.hamcrest.Matchers.containsInAnyOrder("password", "username")));
  }

  /** PRD 19 and M1: every demo account (3 staff + core and reserve crew) can log in. */
  @Test
  void everyDemoAccountCanLogIn() throws Exception {
    List<String> usernames = jdbc.queryForList("select username from users", String.class);
    assertThat(usernames).hasSize(DemoDataConstants.USERS);

    for (String username : usernames) {
      login(username, DEMO_PASSWORD).andExpect(status().isOk());
    }
  }
}
