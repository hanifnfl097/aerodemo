package com.aerodemo.roster.api.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 13.12 {@code GET /reports/workload}; column definitions in ADR 0002. */
class WorkloadReportIT extends RosterFixtures {

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  private MvcResult report() throws Exception {
    return mockMvc
        .perform(
            as(SCHEDULER, get("/api/v1/reports/workload").param("periodId", periodId().toString())))
        .andExpect(status().isOk())
        .andReturn();
  }

  private Map<String, Object> rowOf(MvcResult result, String employeeNo) throws Exception {
    List<Map<String, Object>> rows =
        read(result, "$.crew[?(@.employeeNo == '" + employeeNo + "')]");
    assertThat(rows).hasSize(1);
    return rows.getFirst();
  }

  /**
   * T1 (PRD 19): AD-1003 flies five CGK-KNO-CGK day trips on 4 to 8 January, 07:00 to 13:15 WIB
   * with 5h30 block each; cockpit report 60 minutes before, release 30 minutes after.
   */
  @Test
  void dayTripsCountBlockFdpAndDutyDaysByHand() throws Exception {
    Map<String, Object> t1 = rowOf(report(), DemoDataConstants.T1_CREW);

    assertThat(t1)
        .containsEntry("position", "CAPTAIN")
        .containsEntry("flightMinutes", 5 * 330)
        .containsEntry("fdpMinutes", 5 * 465) // 06:00 to 13:45
        .containsEntry("dutyDays", 5)
        .containsEntry("layoverNights", 0)
        .containsEntry("daysOff", 31 - 5);
  }

  /** A three-day pairing: duties on three dates, two nights away; leave days are not days off. */
  @Test
  void aThreeDayPairingHasTwoLayoverNightsAndLeaveIsNotADayOff() throws Exception {
    String reserve = "AD-1031"; // reserve purser: no duties, no leave in the seed
    UUID pairing =
        jdbc.queryForObject(
            """
            select p.id from pairings p
             where p.roster_period_id = ? and p.code not like 'P2701-T%'
               and (select count(*) from pairing_legs l where l.pairing_id = p.id) = 4
               and not exists (select 1 from assignments a
                                where a.pairing_id = p.id and a.position = 'PURSER')
             order by p.code limit 1
            """,
            UUID.class, periodId());
    assign(pairing, reserve, "PURSER", 1);
    // Cabin: report 75 minutes before each duty's first departure, release 30 after its last.
    int fdp =
        jdbc.queryForObject(
            """
            select sum(extract(epoch from (d.last_arrival + interval '30 minutes')
                                        - (d.first_departure - interval '75 minutes')) / 60)::int
              from (select min(f.sched_departure) as first_departure,
                           max(f.sched_arrival) as last_arrival
                      from pairing_legs l join flights f on f.id = l.flight_id
                     where l.pairing_id = ? group by l.duty_no) d
            """,
            Integer.class,
            pairing);
    int block =
        jdbc.queryForObject(
            "select sum(extract(epoch from f.sched_arrival - f.sched_departure) / 60)::int"
                + " from pairing_legs l join flights f on f.id = l.flight_id where l.pairing_id = ?",
            Integer.class,
            pairing);
    // Two days of training away from the pairing's three dates.
    int firstDay =
        jdbc.queryForObject(
            "select extract(day from min(f.sched_departure at time zone 'Asia/Jakarta'))::int"
                + " from pairing_legs l join flights f on f.id = l.flight_id where l.pairing_id = ?",
            Integer.class,
            pairing);
    String leave = firstDay >= 5 ? "2027-01-01" : "2027-01-30";
    jdbc.update(
        "insert into crew_absences (crew_member_id, type, start_date, end_date)"
            + " values (?, 'TRAINING', cast(? as date), cast(? as date) + 1)",
        crewId(reserve),
        leave,
        leave);

    Map<String, Object> row = rowOf(report(), reserve);

    assertThat(row)
        .containsEntry("flightMinutes", block)
        .containsEntry("fdpMinutes", fdp)
        .containsEntry("dutyDays", 3)
        .containsEntry("layoverNights", 2)
        .containsEntry("daysOff", 31 - 3 - 2);
  }

  @Test
  void everyActiveCrewMemberHasARowAndPositionsSummariseThem() throws Exception {
    MvcResult result = report();

    List<String> employeeNos = read(result, "$.crew[*].employeeNo");
    assertThat(employeeNos).hasSize(DemoDataConstants.CREW_MEMBERS).isSorted();
    List<Map<String, Object>> positions = read(result, "$.positions");
    assertThat(positions)
        .extracting(p -> p.get("position"))
        .containsExactly("CAPTAIN", "FIRST_OFFICER", "PURSER", "FLIGHT_ATTENDANT");
    for (Map<String, Object> position : positions) {
      List<Number> minutes =
          read(result, "$.crew[?(@.position == '" + position.get("position") + "')].flightMinutes");
      double mean = minutes.stream().mapToLong(Number::longValue).average().orElseThrow();
      double std =
          Math.sqrt(
              minutes.stream()
                  .mapToDouble(m -> Math.pow(m.longValue() - mean, 2))
                  .average()
                  .orElseThrow());
      assertThat(((Number) position.get("crewCount")).intValue()).isEqualTo(minutes.size());
      assertThat(((Number) position.get("min")).longValue())
          .isEqualTo(minutes.stream().mapToLong(Number::longValue).min().orElseThrow());
      assertThat(((Number) position.get("max")).longValue())
          .isEqualTo(minutes.stream().mapToLong(Number::longValue).max().orElseThrow());
      assertThat(((Number) position.get("mean")).doubleValue()).isCloseTo(mean, within(0.01));
      assertThat(((Number) position.get("stdDev")).doubleValue()).isCloseTo(std, within(0.01));
    }
  }

  @Test
  void periodIdIsRequiredAndMustExist() throws Exception {
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/reports/workload")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    mockMvc
        .perform(
            as(
                SCHEDULER,
                get("/api/v1/reports/workload").param("periodId", UUID.randomUUID().toString())))
        .andExpect(status().isNotFound());
  }

  @Test
  void crewCannotReadTheReport() throws Exception {
    mockMvc
        .perform(as(CREW, get("/api/v1/reports/workload").param("periodId", periodId().toString())))
        .andExpect(status().isForbidden());
  }
}
