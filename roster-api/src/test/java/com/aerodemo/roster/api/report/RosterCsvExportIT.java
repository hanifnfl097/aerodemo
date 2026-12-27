package com.aerodemo.roster.api.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/** {@code GET /reports/roster.csv}: one row per assignment of a period (ADR 0002 item 87). */
class RosterCsvExportIT extends RosterFixtures {

  private static final String HEADER =
      "Kode pairing,Lapor,Bebas tugas,Rute,Tipe pesawat,Posisi,Nomor pegawai,Nama,Menit terbang";
  private static final List<String> POSITION_ORDER =
      List.of("Kapten", "Kopilot", "Purser", "Pramugari/a");

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  private MvcResult export(String username, UUID periodId) throws Exception {
    return mockMvc
        .perform(
            as(username, get("/api/v1/reports/roster.csv").param("periodId", periodId.toString())))
        .andReturn();
  }

  private MvcResult exportOk(UUID periodId) throws Exception {
    MvcResult result = export(SCHEDULER, periodId);
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    return result;
  }

  /** Lines without the BOM and without the trailing CRLF of the last row. */
  private static List<String> lines(MvcResult result) {
    String text = body(result);
    assertThat(text).startsWith("\uFEFF").endsWith("\r\n");
    return List.of(text.substring(1, text.length() - 2).split("\r\n", -1));
  }

  private static List<String> rowsOf(List<String> lines, String employeeNo) {
    return lines.stream().filter(l -> l.contains("," + employeeNo + ",")).toList();
  }

  @Test
  void fileIsUtf8CsvWithBomCrlfAndAnAttachmentName() throws Exception {
    MvcResult result = exportOk(periodId());

    assertThat(result.getResponse().getContentType()).isEqualTo("text/csv;charset=UTF-8");
    assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
        .isEqualTo("attachment; filename=\"roster-2027-01-01-2027-01-31.csv\"");
    byte[] bytes = result.getResponse().getContentAsByteArray();
    assertThat(Arrays.copyOf(bytes, 3)).containsExactly(0xEF, 0xBB, 0xBF);
    String text = new String(bytes, StandardCharsets.UTF_8);
    assertThat(text.replace("\r\n", "")).doesNotContain("\n").doesNotContain("\r");
  }

  @Test
  void headerThenOneRowPerAssignmentOfActivePairings() throws Exception {
    List<String> lines = lines(exportOk(periodId()));

    assertThat(lines.getFirst()).isEqualTo(HEADER);
    Integer assignments =
        jdbc.queryForObject(
            """
            select count(*) from assignments a
              join pairings p on p.id = a.pairing_id
             where p.roster_period_id = ? and p.status = 'ACTIVE'
            """,
            Integer.class,
            periodId());
    assertThat(assignments).isPositive();
    assertThat(lines).hasSize(assignments + 1);
  }

  /**
   * T1 (PRD 19): AD-1003 flies five CGK-KNO-CGK day trips on 4 to 8 January, 07:00 to 13:15 WIB
   * with 5h30 block each; cockpit report 60 minutes before, release 30 minutes after.
   */
  @Test
  void captainDayTripsByHandInJakartaTime() throws Exception {
    List<String> rows = rowsOf(lines(exportOk(periodId())), DemoDataConstants.T1_CREW);
    Map<String, Object> facts =
        jdbc.queryForMap(
            """
            select c.full_name, t.code as aircraft
              from crew_members c, pairings p
              join aircraft_types t on t.id = p.aircraft_type_id
             where c.employee_no = ? and p.code = 'P2701-T1-1' and p.roster_period_id = ?
            """,
            DemoDataConstants.T1_CREW,
            periodId());

    assertThat(rows)
        .containsExactly(
            List.of(1, 2, 3, 4, 5).stream()
                .map(
                    i ->
                        String.join(
                            ",",
                            "P2701-T1-" + i,
                            "2027-01-0" + (3 + i) + " 06:00",
                            "2027-01-0" + (3 + i) + " 13:45",
                            "CGK-KNO-CGK",
                            (String) facts.get("aircraft"),
                            "Kapten",
                            DemoDataConstants.T1_CREW,
                            (String) facts.get("full_name"),
                            "330"))
                .toArray(String[]::new));
  }

  /** Cabin crew report 75 minutes before the first departure, cockpit 60 (PRD 10). */
  @Test
  void cabinCrewOnTheSamePairingReportEarlier() throws Exception {
    String purser = addCrewmate("P2701-T1-1", "PURSER");

    // The purser may hold other seeded pairings; only the T1 day trip matters here.
    List<String> rows =
        rowsOf(lines(exportOk(periodId())), purser).stream()
            .filter(r -> r.startsWith("P2701-T1-1,"))
            .toList();

    assertThat(rows).hasSize(1);
    assertThat(rows.getFirst())
        .startsWith("P2701-T1-1,2027-01-04 05:45,2027-01-04 13:45,CGK-KNO-CGK,")
        .contains(",Purser," + purser + ",")
        .endsWith(",330");
  }

  /** The cabin label matches the web app's "Pramugari/a" (ADR 0002 item 88). */
  @Test
  void flightAttendantRowsUseThePramugariLabel() throws Exception {
    String attendant = addCrewmate("P2701-T1-1", "FLIGHT_ATTENDANT");

    List<String> rows =
        rowsOf(lines(exportOk(periodId())), attendant).stream()
            .filter(r -> r.startsWith("P2701-T1-1,"))
            .toList();

    assertThat(rows).hasSize(1);
    assertThat(rows.getFirst())
        .startsWith("P2701-T1-1,2027-01-04 05:45,2027-01-04 13:45,CGK-KNO-CGK,")
        .contains(",Pramugari/a," + attendant + ",");
  }

  @Test
  void rowsAreSortedByReportThenPairingThenPositionThenEmployeeNo() throws Exception {
    List<String> rows = lines(exportOk(periodId())).stream().skip(1).toList();
    // No seeded name or code contains a comma, so a plain split is enough here.
    Comparator<String[]> order =
        Comparator.<String[], String>comparing(r -> r[1])
            .thenComparing(r -> r[0])
            .thenComparing(r -> POSITION_ORDER.indexOf(r[5]))
            .thenComparing(r -> r[6]);
    List<String[]> cells = rows.stream().map(r -> r.split(",", -1)).toList();

    assertThat(cells).allSatisfy(c -> assertThat(c).hasSize(9));
    assertThat(cells).allSatisfy(c -> assertThat(POSITION_ORDER).contains(c[5]));
    assertThat(cells).isSortedAccordingTo(order);
  }

  @Test
  void everyPeriodStatusCanBeExported() throws Exception {
    for (String status : List.of("DRAFT", "PUBLISHED", "ARCHIVED")) {
      setPeriodStatus(status);
      assertThat(lines(exportOk(periodId())).size()).as(status).isGreaterThan(1);
    }
  }

  @Test
  void aPeriodWithoutAssignmentsHasOnlyTheHeader() throws Exception {
    MvcResult created =
        mockMvc
            .perform(
                as(
                    SCHEDULER,
                    withJson(
                        post("/api/v1/roster-periods"),
                        Map.of(
                            "name", "2027-03",
                            "startDate", "2027-03-01",
                            "endDate", "2027-03-31"))))
            .andExpect(status().isCreated())
            .andReturn();
    UUID empty = UUID.fromString(read(created, "$.id"));

    assertThat(lines(exportOk(empty))).containsExactly(HEADER);
  }

  @Test
  void adminMayExportTooButCrewMayNot() throws Exception {
    assertThat(export(ADMIN, periodId()).getResponse().getStatus()).isEqualTo(200);
    assertThat(export(CREW, periodId()).getResponse().getStatus()).isEqualTo(403);
  }

  @Test
  void unknownPeriodIsNotFound() throws Exception {
    assertThat(export(SCHEDULER, UUID.randomUUID()).getResponse().getStatus()).isEqualTo(404);
  }
}
