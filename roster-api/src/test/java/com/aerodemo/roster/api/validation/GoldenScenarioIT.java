package com.aerodemo.roster.api.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.MvcResult;

/**
 * PRD 19 golden scenarios T1 to T8 on the demo seed, through {@code POST /assignments/validate}:
 * each action yields exactly the documented set of violation codes.
 */
class GoldenScenarioIT extends RosterFixtures {

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  static Stream<Arguments> scenarios() {
    return Stream.of(
        Arguments.of("T1", "P2701-T1-6", "AD-1003", "CAPTAIN", Set.of("FLIGHT_TIME_7D_EXCEEDED")),
        Arguments.of(
            "T2",
            "P2701-T2-B",
            "AD-1017",
            "FLIGHT_ATTENDANT",
            Set.of("REDUCED_REST_USED", "COMPENSATORY_REST_MISSING")),
        Arguments.of(
            "T3-A", "P2701-T3-A", "AD-1007", "FIRST_OFFICER", Set.of("CREDENTIAL_EXPIRING_SOON")),
        Arguments.of(
            "T3-B", "P2701-T3-B", "AD-1007", "FIRST_OFFICER", Set.of("CREDENTIAL_EXPIRED")),
        Arguments.of("T4", "P2701-T4-1", "AD-1009", "FIRST_OFFICER", Set.of("ABSENCE_CONFLICT")),
        Arguments.of(
            "T5", "P2701-T5-1", "AD-1010", "FIRST_OFFICER", Set.of("QUALIFICATION_MISSING")),
        Arguments.of("T6", "P2701-T6-B", "AD-1001", "CAPTAIN", Set.of("ASSIGNMENT_OVERLAP")),
        Arguments.of("T7 cockpit", "P2701-T7-1", "AD-1001", "CAPTAIN", Set.of("FDP_EXCEEDED")),
        Arguments.of(
            "T7 cabin", "P2701-T7-1", "AD-1017", "FLIGHT_ATTENDANT", Set.of("FDP_EXCEEDED")),
        Arguments.of("T8", "P2701-T8-7", "AD-1015", "PURSER", Set.of("WEEKLY_REST_MISSING")));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("scenarios")
  void actionYieldsExactlyTheDocumentedCodes(
      String scenario, String pairing, String employeeNo, String position, Set<String> codes)
      throws Exception {
    String body = validate(pairing, employeeNo, position);

    List<String> found = JsonPath.read(body, "$.violations[*].code");
    assertThat(Set.copyOf(found)).as(scenario).isEqualTo(codes);
    boolean hasError =
        !JsonPath.<List<Object>>read(body, "$.violations[?(@.severity == 'ERROR')]").isEmpty();
    assertThat((Boolean) JsonPath.read(body, "$.allowed")).isEqualTo(!hasError);
    List<String> messages = JsonPath.read(body, "$.violations[*].message");
    assertThat(messages).allSatisfy(m -> assertThat(m).contains(employeeNo));
  }

  /** T1: 27h30 already flown plus 4h is 31.5 against 30, in decimal hours. */
  @Test
  void t1ReportsHoursAsDecimals() throws Exception {
    String body = validate("P2701-T1-6", "AD-1003", "CAPTAIN");

    assertThat(JsonPath.<Object>read(body, "$.violations[0].actual").toString()).isEqualTo("31.5");
    assertThat(JsonPath.<Object>read(body, "$.violations[0].limit").toString()).isEqualTo("30");
    assertThat((String) JsonPath.read(body, "$.violations[0].unit")).isEqualTo("HOURS");
    assertThat((String) JsonPath.read(body, "$.violations[0].crew.fullName")).isNotBlank();
    assertThat((String) JsonPath.read(body, "$.violations[0].message"))
        .contains("31 jam 30 menit")
        .contains("30 jam")
        .endsWith("(R02).");
  }

  /** T1 before the action: the period already warns that the 7-day limit is near. */
  @Test
  void t1WarningIsInThePeriodBeforeTheAction() throws Exception {
    String body =
        body(
            mockMvc
                .perform(
                    as(
                        SCHEDULER,
                        get(
                            "/api/v1/roster-periods/"
                                + periodId()
                                + "/violations?code=LIMIT_NEARLY_REACHED&crewMemberId="
                                + crewId("AD-1003"))))
                .andExpect(status().isOk())
                .andReturn());

    assertThat(JsonPath.<List<String>>read(body, "$.violations[*].severity"))
        .isNotEmpty()
        .containsOnly("WARNING");
  }

  /** T8: the 7-day window starts on 1 January; without T8-7 the purser has no violation. */
  @Test
  void t8WindowStartsOnTheFirstOfJanuaryAndTheSetUpIsClean() throws Exception {
    String body = validate("P2701-T8-7", "AD-1015", "PURSER");
    assertThat((String) JsonPath.read(body, "$.violations[0].windowStart"))
        .isEqualTo("2026-12-31T17:00:00Z");
    assertThat((String) JsonPath.read(body, "$.violations[0].message"))
        .contains("1 Jan 2027 sampai 7 Jan 2027");

    String period =
        body(
            mockMvc
                .perform(
                    as(
                        SCHEDULER,
                        get(
                            "/api/v1/roster-periods/"
                                + periodId()
                                + "/violations?crewMemberId="
                                + crewId("AD-1015"))))
                .andReturn());
    assertThat((Integer) JsonPath.read(period, "$.violations.length()")).isZero();
  }

  private String validate(String pairing, String employeeNo, String position) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                withJson(
                    as(SCHEDULER, post("/api/v1/assignments/validate")),
                    assignmentBody(pairingId(pairing), crewId(employeeNo), position, 1)))
            .andExpect(status().isOk())
            .andReturn();
    return body(result);
  }
}
