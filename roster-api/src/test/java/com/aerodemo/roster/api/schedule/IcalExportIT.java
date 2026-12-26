package com.aerodemo.roster.api.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.fortuna.ical4j.data.CalendarBuilder;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.Component;
import net.fortuna.ical4j.model.Property;
import net.fortuna.ical4j.model.component.VEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/** PRD 18.1: {@code GET /me/schedule.ics}, read back with ical4j. */
class IcalExportIT extends RosterFixtures {

  private static final String T1_USER = DemoDataConstants.crewUsername(DemoDataConstants.T1_CREW);
  private static final String T4_USER = DemoDataConstants.crewUsername(DemoDataConstants.T4_CREW);

  @Override
  protected boolean keepSeededAssignments() {
    return true;
  }

  private MvcResult export(String user) throws Exception {
    return mockMvc
        .perform(
            as(user, get("/api/v1/me/schedule.ics"))
                .param("from", "2027-01-01")
                .param("to", "2027-01-31"))
        .andExpect(status().isOk())
        .andReturn();
  }

  private static String text(MvcResult result) {
    return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
  }

  private static Calendar parse(MvcResult result) throws Exception {
    return new CalendarBuilder().build(new StringReader(text(result)));
  }

  private static List<VEvent> events(Calendar calendar) {
    return calendar.getComponents(Component.VEVENT);
  }

  private static String value(VEvent event, String property) {
    return event.getProperty(property).map(Property::getValue).orElseThrow();
  }

  private static List<String> uids(Calendar calendar) {
    return events(calendar).stream().map(e -> value(e, Property.UID)).toList();
  }

  @Test
  void publishedDutiesBecomeOneEventEachWithTheDocumentedFields() throws Exception {
    setPeriodStatus("PUBLISHED");

    MvcResult result = export(T1_USER);

    assertThat(result.getResponse().getContentType()).isEqualTo("text/calendar;charset=UTF-8");
    assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
        .isEqualTo("attachment; filename=\"jadwal-AD-1003-2027-01-01-2027-01-31.ics\"");
    String raw = text(result);
    assertThat(raw).startsWith("BEGIN:VCALENDAR\r\n").contains("\r\nEND:VCALENDAR");
    assertThat(raw.replace("\r\n", "")).doesNotContain("\n");
    // RFC 5545 3.7.4: a single version value, not a "min;max" pair.
    assertThat(raw).contains("\r\nVERSION:2.0\r\n");
    Calendar calendar = parse(result);
    assertThat(calendar.getProperty(Property.PRODID).map(Property::getValue))
        .contains("-//AeroDemo Airways//Crew Roster//ID");
    assertThat(calendar.getProperty(Property.METHOD).map(Property::getValue)).contains("PUBLISH");
    assertThat(calendar.getProperty("X-WR-CALNAME").map(Property::getValue))
        .contains("Jadwal AeroDemo");
    assertThat(calendar.getProperty("X-WR-TIMEZONE").map(Property::getValue))
        .contains("Asia/Jakarta");

    // T1: five day trips 4 to 8 January, one duty each.
    List<VEvent> events = events(calendar);
    assertThat(events).hasSize(5);
    VEvent first = events.getFirst();
    assertThat(value(first, Property.SUMMARY)).isEqualTo("P2701-T1-1 CPT: CGK-KNO-CGK");
    assertThat(value(first, Property.LOCATION)).isEqualTo("CGK");
    // Report 06:00 WIB on 4 January, release 13:45 WIB, both in UTC.
    assertThat(value(first, Property.DTSTART)).isEqualTo("20270103T230000Z");
    assertThat(value(first, Property.DTEND)).isEqualTo("20270104T064500Z");
    assertThat(value(first, Property.DESCRIPTION).split("\n"))
        .hasSize(2)
        .allSatisfy(line -> assertThat(line).contains(" WIB - ").endsWith(" WIB"));
    assertThat(value(first, Property.UID)).matches("[0-9a-f-]{36}-d1@aerodemo\\.example");
    assertThat(value(first, Property.DTSTAMP))
        .isEqualTo(
            java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
                .withZone(java.time.ZoneOffset.UTC)
                .format(clock.instant()));
  }

  @Test
  void uidsStayTheSameAcrossExports() throws Exception {
    setPeriodStatus("PUBLISHED");

    List<String> first = uids(parse(export(T1_USER)));
    clock.advance(java.time.Duration.ofHours(3));
    forgetTokens();
    List<String> second = uids(parse(export(T1_USER)));

    assertThat(second).isEqualTo(first).doesNotHaveDuplicates();
  }

  @Test
  void draftPeriodsAreNotExported() throws Exception {
    assertThat(events(parse(export(T1_USER)))).isEmpty();
  }

  /** T4: annual leave 12 to 14 January becomes one all-day event, end date exclusive. */
  @Test
  void absencesAreAllDayEvents() throws Exception {
    Calendar calendar = parse(export(T4_USER));

    List<VEvent> events = events(calendar);
    assertThat(events).hasSize(1);
    VEvent leave = events.getFirst();
    assertThat(value(leave, Property.SUMMARY)).isEqualTo("Cuti tahunan");
    assertThat(value(leave, Property.DTSTART)).isEqualTo("20270112");
    assertThat(value(leave, Property.DTEND)).isEqualTo("20270115");
    assertThat(text(export(T4_USER))).contains("DTSTART;VALUE=DATE:20270112");
    assertThat(value(leave, Property.UID)).matches("[0-9a-f-]{36}@aerodemo\\.example");
  }

  /** The file holds only the caller's own schedule; staff have no schedule to export. */
  /** ADR 0002 item 86: crewmates are shown in the app only, never written to the iCal file. */
  @Test
  void crewmatesAreNotExported() throws Exception {
    String first =
        jdbc.queryForObject(
            "select p.code from assignments a join pairings p on p.id = a.pairing_id"
                + " where a.crew_member_id = ? order by p.span_start limit 1",
            String.class,
            crewId(DemoDataConstants.T1_CREW));
    addCrewmate(first, "FIRST_OFFICER");
    setPeriodStatus("PUBLISHED");
    List<String> names =
        jdbc.queryForList(
            """
            select distinct c.full_name from assignments mine
            join pairings p on p.id = mine.pairing_id
            join assignments other on other.pairing_id = p.id
            join crew_members c on c.id = other.crew_member_id
            where mine.crew_member_id = ? and other.crew_member_id <> mine.crew_member_id
              and p.span_start < '2027-02-01'
            """,
            String.class,
            crewId(DemoDataConstants.T1_CREW));
    assertThat(names).isNotEmpty();
    Calendar calendar = parse(export(T1_USER));
    String exported =
        events(calendar).stream()
            .flatMap(e -> e.getProperties().stream())
            .map(Property::getValue)
            .reduce("", (a, b) -> a + "\n" + b);
    assertThat(exported).doesNotContain(names);
  }

  @Test
  void onlyTheCallersOwnScheduleIsExported() throws Exception {
    setPeriodStatus("PUBLISHED");

    MvcResult other = export("ad-1002");

    assertThat(other.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
        .contains("jadwal-AD-1002-");
    assertThat(uids(parse(other))).doesNotContainAnyElementsOf(uids(parse(export(T1_USER))));
    mockMvc
        .perform(as(SCHEDULER, get("/api/v1/me/schedule.ics")))
        .andExpect(status().isForbidden());
  }

  @ParameterizedTest
  @ValueSource(strings = {"2028-01-02", "2026-12-31"})
  void rangesLongerThan366DaysOrBackwardsAreRejected(String to) throws Exception {
    mockMvc
        .perform(
            as(T1_USER, get("/api/v1/me/schedule.ics")).param("from", "2027-01-01").param("to", to))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  /** 1 January 2027 to 1 January 2028 is 366 days, both ends included. */
  @Test
  void aFullYearIsAllowed() throws Exception {
    mockMvc
        .perform(
            as(T1_USER, get("/api/v1/me/schedule.ics"))
                .param("from", "2027-01-01")
                .param("to", "2028-01-01"))
        .andExpect(status().isOk());
  }
}
