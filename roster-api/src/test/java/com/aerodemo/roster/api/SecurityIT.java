package com.aerodemo.roster.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.AbstractApiIT;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Mandatory security tests of PRD 14 that apply from M1 (items 1, 2, 3, 4, 7; 5 and 6 in AuthIT).
 */
class SecurityIT extends AbstractApiIT {

  /** Paths the PRD 14 whitelist opens to anonymous callers. */
  private static final Set<String> PUBLIC = Set.of("/api/v1/auth/login", "/api/v1/auth/refresh");

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping handlerMapping;

  /** Item 1: every endpoint of this application outside the whitelist answers 401 without token. */
  @Test
  void everyNonPublicEndpointRequiresAToken() throws Exception {
    List<String> checked = new ArrayList<>();
    for (Map.Entry<RequestMappingInfo, ?> entry : handlerMapping.getHandlerMethods().entrySet()) {
      RequestMappingInfo info = entry.getKey();
      for (String pattern : info.getPatternValues()) {
        if (!pattern.startsWith("/api/") || PUBLIC.contains(pattern)) {
          continue;
        }
        String path = pattern.replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
        for (RequestMethod method : info.getMethodsCondition().getMethods()) {
          mockMvc
              .perform(request(HttpMethod.valueOf(method.name()), path))
              .andExpect(status().isUnauthorized())
              .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
          checked.add(method + " " + pattern);
        }
      }
    }
    assertThat(checked).hasSizeGreaterThanOrEqualTo(25);
  }

  @Test
  void whitelistIsReachableWithoutToken() throws Exception {
    mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    mockMvc
        .perform(withJson(post("/api/v1/auth/refresh"), Map.of("refreshToken", "x")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void actuatorEndpointsOutsideTheWhitelistNeedAToken() throws Exception {
    mockMvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
  }

  /** Item 2: a token whose role claim was edited keeps the old signature and is rejected. */
  @Test
  void tokenWithTamperedRoleIsRejected() throws Exception {
    String[] parts = token(CREW).split("\\.");
    String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
    String forged =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                payload.replace("\"CREW\"", "\"ADMIN\"").getBytes(StandardCharsets.UTF_8));
    assertThat(forged).isNotEqualTo(parts[1]);

    mockMvc
        .perform(
            get("/api/v1/users")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer " + parts[0] + "." + forged + "." + parts[2]))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void tokenWithWrongSignatureIsRejected() throws Exception {
    String[] parts = token(ADMIN).split("\\.");
    String otherSignature = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);

    mockMvc
        .perform(
            get("/api/v1/auth/me")
                .header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer " + parts[0] + "." + parts[1] + "." + otherSignature))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void unsignedTokenIsRejected() throws Exception {
    String[] parts = token(ADMIN).split("\\.");
    String none =
        Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));

    mockMvc
        .perform(
            get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + none + "." + parts[1] + "."))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void garbageTokenIsRejected() throws Exception {
    mockMvc
        .perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  /** Item 3: roles outside the PRD 14 matrix get 403 FORBIDDEN. Bodies are irrelevant for 403. */
  static Stream<Arguments> forbiddenCalls() {
    String any = UUID.randomUUID().toString();
    return Stream.of(
        // Kelola pengguna: ADMIN only
        Arguments.of(SCHEDULER, "GET", "/api/v1/users"),
        Arguments.of(CREW, "GET", "/api/v1/users"),
        Arguments.of(SCHEDULER, "POST", "/api/v1/users"),
        Arguments.of(SCHEDULER, "GET", "/api/v1/users/" + any),
        Arguments.of(CREW, "PATCH", "/api/v1/users/" + any),
        // Kelola bandara, tipe pesawat, komplemen: ADMIN only
        Arguments.of(SCHEDULER, "POST", "/api/v1/airports"),
        Arguments.of(CREW, "PUT", "/api/v1/airports/" + any),
        Arguments.of(SCHEDULER, "POST", "/api/v1/aircraft-types"),
        Arguments.of(SCHEDULER, "PUT", "/api/v1/aircraft-types/" + any),
        Arguments.of(CREW, "PUT", "/api/v1/aircraft-types/" + any + "/complements"),
        // Ubah data kru, kualifikasi, kredensial: ADMIN only; SCHEDULER views
        Arguments.of(CREW, "GET", "/api/v1/crew-members"),
        Arguments.of(SCHEDULER, "POST", "/api/v1/crew-members"),
        Arguments.of(SCHEDULER, "PUT", "/api/v1/crew-members/" + any),
        Arguments.of(SCHEDULER, "POST", "/api/v1/crew-members/" + any + "/qualifications"),
        Arguments.of(SCHEDULER, "DELETE", "/api/v1/crew-members/" + any + "/qualifications/" + any),
        Arguments.of(SCHEDULER, "POST", "/api/v1/crew-members/" + any + "/credentials"),
        Arguments.of(SCHEDULER, "PUT", "/api/v1/crew-members/" + any + "/credentials/" + any),
        Arguments.of(CREW, "POST", "/api/v1/crew-members/" + any + "/credentials"),
        // Tambah dan hapus absensi manual: ADMIN and SCHEDULER
        Arguments.of(CREW, "POST", "/api/v1/crew-members/" + any + "/absences"),
        Arguments.of(CREW, "DELETE", "/api/v1/crew-members/" + any + "/absences/" + any),
        // Buat dan ubah periode, penerbangan, pairing: ADMIN and SCHEDULER
        Arguments.of(CREW, "POST", "/api/v1/roster-periods"),
        Arguments.of(CREW, "GET", "/api/v1/flights"),
        Arguments.of(CREW, "GET", "/api/v1/flights/" + any),
        Arguments.of(CREW, "POST", "/api/v1/flights"),
        Arguments.of(CREW, "PUT", "/api/v1/flights/" + any),
        Arguments.of(CREW, "DELETE", "/api/v1/flights/" + any),
        Arguments.of(CREW, "POST", "/api/v1/pairings"),
        Arguments.of(CREW, "PUT", "/api/v1/pairings/" + any + "/legs"),
        Arguments.of(CREW, "DELETE", "/api/v1/pairings/" + any),
        // Penugasan, validasi dry-run, kandidat: SCHEDULER only
        Arguments.of(ADMIN, "GET", "/api/v1/pairings/" + any + "/candidates?position=CAPTAIN"),
        Arguments.of(CREW, "GET", "/api/v1/pairings/" + any + "/candidates?position=CAPTAIN"),
        Arguments.of(CREW, "GET", "/api/v1/assignments"),
        Arguments.of(ADMIN, "POST", "/api/v1/assignments"),
        Arguments.of(CREW, "POST", "/api/v1/assignments"),
        Arguments.of(ADMIN, "POST", "/api/v1/assignments/validate"),
        Arguments.of(CREW, "POST", "/api/v1/assignments/validate"),
        Arguments.of(ADMIN, "PUT", "/api/v1/assignments/" + any),
        Arguments.of(ADMIN, "DELETE", "/api/v1/assignments/" + any),
        // Terbitkan periode: SCHEDULER; buka kembali: ADMIN; arsipkan: ADMIN and SCHEDULER
        Arguments.of(ADMIN, "POST", "/api/v1/roster-periods/" + any + "/publish"),
        Arguments.of(CREW, "POST", "/api/v1/roster-periods/" + any + "/publish"),
        Arguments.of(SCHEDULER, "POST", "/api/v1/roster-periods/" + any + "/reopen"),
        Arguments.of(CREW, "POST", "/api/v1/roster-periods/" + any + "/reopen"),
        Arguments.of(CREW, "POST", "/api/v1/roster-periods/" + any + "/archive"),
        // Lihat roster DRAFT dan pelanggaran: ADMIN and SCHEDULER
        Arguments.of(CREW, "GET", "/api/v1/roster-periods/" + any + "/summary"),
        Arguments.of(CREW, "GET", "/api/v1/roster-periods/" + any + "/violations"),
        // Jadwal dan batas jam pribadi: CREW only
        Arguments.of(ADMIN, "GET", "/api/v1/me/schedule"),
        Arguments.of(SCHEDULER, "GET", "/api/v1/me/schedule"),
        Arguments.of(ADMIN, "GET", "/api/v1/me/limits"),
        Arguments.of(SCHEDULER, "GET", "/api/v1/me/limits"),
        Arguments.of(ADMIN, "GET", "/api/v1/me/schedule.ics"),
        Arguments.of(SCHEDULER, "GET", "/api/v1/me/schedule.ics"),
        // Laporan beban kerja: ADMIN and SCHEDULER
        Arguments.of(CREW, "GET", "/api/v1/reports/workload?periodId=" + any),
        // Reset demo: ADMIN only
        Arguments.of(SCHEDULER, "POST", "/api/v1/admin/demo-data/reset"),
        Arguments.of(CREW, "POST", "/api/v1/admin/demo-data/reset"),
        // Metrik: ADMIN only
        Arguments.of(SCHEDULER, "GET", "/actuator/prometheus"),
        Arguments.of(CREW, "GET", "/actuator/prometheus"),
        // Baca audit: ADMIN and SCHEDULER
        Arguments.of(CREW, "GET", "/api/v1/audit-events"),
        Arguments.of(CREW, "GET", "/api/v1/audit-events/" + any),
        // Ajukan dan batalkan cuti: CREW; setujui dan tolak cuti: SCHEDULER
        Arguments.of(ADMIN, "POST", "/api/v1/leave-requests"),
        Arguments.of(SCHEDULER, "POST", "/api/v1/leave-requests"),
        Arguments.of(ADMIN, "GET", "/api/v1/leave-requests"),
        Arguments.of(SCHEDULER, "POST", "/api/v1/leave-requests/" + any + "/cancel"),
        Arguments.of(ADMIN, "POST", "/api/v1/leave-requests/" + any + "/approve"),
        Arguments.of(CREW, "POST", "/api/v1/leave-requests/" + any + "/approve"),
        Arguments.of(CREW, "POST", "/api/v1/leave-requests/" + any + "/reject"),
        // Tukar jadwal: CREW mengajukan dan menjawab; SCHEDULER memutuskan
        Arguments.of(ADMIN, "POST", "/api/v1/swap-requests"),
        Arguments.of(SCHEDULER, "POST", "/api/v1/swap-requests"),
        Arguments.of(ADMIN, "GET", "/api/v1/swap-requests"),
        Arguments.of(SCHEDULER, "POST", "/api/v1/swap-requests/" + any + "/accept"),
        Arguments.of(SCHEDULER, "POST", "/api/v1/swap-requests/" + any + "/decline"),
        Arguments.of(SCHEDULER, "POST", "/api/v1/swap-requests/" + any + "/cancel"),
        Arguments.of(CREW, "POST", "/api/v1/swap-requests/" + any + "/approve"),
        Arguments.of(ADMIN, "POST", "/api/v1/swap-requests/" + any + "/reject"),
        // Solver: SCHEDULER only
        Arguments.of(ADMIN, "POST", "/api/v1/roster-periods/" + any + "/solver-runs"),
        Arguments.of(CREW, "GET", "/api/v1/roster-periods/" + any + "/solver-runs"),
        Arguments.of(ADMIN, "GET", "/api/v1/solver-runs/" + any),
        Arguments.of(CREW, "GET", "/api/v1/solver-runs/" + any + "/suggestions"),
        Arguments.of(ADMIN, "POST", "/api/v1/solver-runs/" + any + "/accept"),
        Arguments.of(CREW, "POST", "/api/v1/solver-runs/" + any + "/cancel"));
  }

  /** Item 4 for rosters: crew see only PUBLISHED periods and their pairings. */
  @Test
  void crewSeesOnlyPublishedPeriodsAndOwnPairings() throws Exception {
    UUID period = periodId();
    // The seed assigns ad-1003 (scenario T1) to P2701-T1-1 to T1-5 (PRD 19 stage 3).
    UUID own = pairingId("P2701-T1-1");
    UUID other = pairingId("P2701-T2-A");

    mockMvc
        .perform(as(CREW, get("/api/v1/roster-periods")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page.totalElements").value(0));
    mockMvc
        .perform(as(CREW, get("/api/v1/roster-periods/" + period)))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(as(CREW, get("/api/v1/pairings")))
        .andExpect(jsonPath("$.page.totalElements").value(0));
    mockMvc.perform(as(CREW, get("/api/v1/pairings/" + own))).andExpect(status().isNotFound());

    setPeriodStatus("PUBLISHED");
    mockMvc
        .perform(as(CREW, get("/api/v1/roster-periods")))
        .andExpect(jsonPath("$.page.totalElements").value(1));
    mockMvc.perform(as(CREW, get("/api/v1/roster-periods/" + period))).andExpect(status().isOk());
    // PRD 14: a crew member sees only the pairings they are assigned to.
    mockMvc
        .perform(as(CREW, get("/api/v1/pairings?periodId=" + period + "&sort=code,asc")))
        .andExpect(jsonPath("$.page.totalElements").value(5))
        .andExpect(jsonPath("$.content[0].id").value(own.toString()));
    mockMvc.perform(as(CREW, get("/api/v1/pairings/" + own))).andExpect(status().isOk());
    mockMvc
        .perform(as(CREW, get("/api/v1/pairings/" + other)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @ParameterizedTest(name = "{0} {1} {2}")
  @MethodSource("forbiddenCalls")
  void roleOutsideTheMatrixIsForbidden(String username, String method, String path)
      throws Exception {
    MockHttpServletRequestBuilder call =
        switch (method) {
          case "GET" -> get(path);
          case "POST" -> withJson(post(path), Map.of());
          case "PUT" -> withJson(put(path), Map.of()).header(HttpHeaders.IF_MATCH, "\"0\"");
          case "PATCH" -> withJson(patch(path), Map.of()).header(HttpHeaders.IF_MATCH, "\"0\"");
          case "DELETE" -> delete(path).header(HttpHeaders.IF_MATCH, "\"0\"");
          default -> throw new IllegalArgumentException(method);
        };

    mockMvc
        .perform(as(username, call))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  /** Item 4 for M1 data: a crew member asking for another crew member's records gets 404. */
  @ParameterizedTest
  @MethodSource("crewReadPaths")
  void crewSeesOwnRecordsButNotOthers(String suffix) throws Exception {
    UUID own = crewId("AD-1003");
    UUID other = crewId("AD-1004");

    mockMvc
        .perform(as(CREW, get("/api/v1/crew-members/" + own + suffix)))
        .andExpect(status().isOk());
    mockMvc
        .perform(as(CREW, get("/api/v1/crew-members/" + other + suffix)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    mockMvc
        .perform(as(CREW, get("/api/v1/crew-members/" + UUID.randomUUID() + suffix)))
        .andExpect(status().isNotFound());
  }

  static Stream<String> crewReadPaths() {
    return Stream.of("", "/qualifications", "/credentials", "/absences", "/schedule", "/limits");
  }

  @ParameterizedTest
  @MethodSource("crewReadPaths")
  void staffSeeEveryCrewMember(String suffix) throws Exception {
    UUID other = crewId("AD-1004");
    for (String staff : List.of(ADMIN, SCHEDULER)) {
      mockMvc
          .perform(as(staff, get("/api/v1/crew-members/" + other + suffix)))
          .andExpect(status().isOk());
    }
  }

  /** Item 7: no hash ever leaves the API, under any spelling. */
  @Test
  void responsesNeverContainHashes() throws Exception {
    List<MvcResult> results = new ArrayList<>();
    results.add(
        mockMvc
            .perform(
                withJson(
                    post("/api/v1/auth/login"),
                    Map.of("username", ADMIN, "password", DEMO_PASSWORD)))
            .andReturn());
    results.add(mockMvc.perform(as(ADMIN, get("/api/v1/users?size=200"))).andReturn());
    results.add(mockMvc.perform(as(ADMIN, get("/api/v1/users/" + userId(CREW)))).andReturn());
    results.add(mockMvc.perform(as(CREW, get("/api/v1/auth/me"))).andReturn());
    results.add(
        mockMvc
            .perform(
                withJson(
                    as(ADMIN, post("/api/v1/users")),
                    Map.of("username", "newuser", "password", "long-enough-pass", "role", "ADMIN")))
            .andReturn());

    String storedHash =
        jdbc.queryForObject(
            "select password_hash from users where username = ?", String.class, ADMIN);
    for (MvcResult result : results) {
      assertThat(result.getResponse().getStatus()).isBetween(200, 201);
      String body = body(result).toLowerCase();
      assertThat(body)
          .doesNotContain(
              "passwordhash", "password_hash", "tokenhash", "token_hash", "$2a$", "$2b$")
          .doesNotContain(storedHash.toLowerCase());
    }
  }
}
