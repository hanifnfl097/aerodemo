package com.aerodemo.roster.api.job;

import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.api.support.RosterFixtures;
import com.aerodemo.roster.persistence.demo.DemoDataConstants;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * PRD 18.2 and 18.3: {@code credential-reminders} with a fixed clock. Seed scenario T3 gives
 * AD-1007 a medical valid until 20 January 2027; every other seed credential ends after June 2027.
 */
class CredentialReminderIT extends RosterFixtures {

  private static final String T3_USER = DemoDataConstants.crewUsername(DemoDataConstants.T3_CREW);

  @Autowired ScheduledJobs jobs;

  /** 10:00 WIB on the given January 2027 day. */
  private void today(int day) {
    clock.set(Instant.parse(String.format("2027-01-%02dT03:00:00Z", day)));
  }

  private List<Map<String, Object>> reminders(String username) {
    return notificationsOf(username).stream()
        .filter(n -> "CREDENTIAL_EXPIRING".equals(n.get("type")))
        .toList();
  }

  private UUID t3MedicalId() {
    return jdbc.queryForObject(
        "select c.id from crew_credentials c join crew_members m on m.id = c.crew_member_id"
            + " where m.employee_no = ? and c.type = 'MEDICAL'",
        UUID.class,
        DemoDataConstants.T3_CREW);
  }

  private String dedupKey(int threshold, String username) {
    return "CRED:"
        + t3MedicalId()
        + ":"
        + DemoDataConstants.T3_MEDICAL_VALID_UNTIL
        + ":"
        + threshold
        + ":"
        + userId(username);
  }

  @Test
  void oneReminderPerThresholdAndRecipientEvenWhenTheJobRunsTwice() {
    today(5); // 15 days left: threshold 30
    assertThat(jobs.sendCredentialReminders()).contains(2);
    assertThat(jobs.sendCredentialReminders()).contains(0);

    today(10); // 10 days left: threshold 14
    assertThat(jobs.sendCredentialReminders()).contains(2);
    today(12); // 8 days left: threshold 14 again, already sent
    assertThat(jobs.sendCredentialReminders()).contains(0);
    today(13); // 7 days left: threshold 7
    assertThat(jobs.sendCredentialReminders()).contains(2);
    today(20); // last valid day: still threshold 7
    assertThat(jobs.sendCredentialReminders()).contains(0);
    today(21); // ended
    assertThat(jobs.sendCredentialReminders()).contains(2);
    assertThat(jobs.sendCredentialReminders()).contains(0);

    assertThat(reminders(T3_USER))
        .extracting(n -> n.get("dedup_key"))
        .containsExactly(
            dedupKey(30, T3_USER),
            dedupKey(14, T3_USER),
            dedupKey(7, T3_USER),
            dedupKey(0, T3_USER));
    assertThat(reminders(ADMIN))
        .extracting(n -> n.get("dedup_key"))
        .containsExactly(
            dedupKey(30, ADMIN), dedupKey(14, ADMIN), dedupKey(7, ADMIN), dedupKey(0, ADMIN));
    // Nobody else hears about it: not the schedulers, not other crew.
    assertThat(
            jdbc.queryForObject(
                "select count(*) from notifications where type = 'CREDENTIAL_EXPIRING'",
                Integer.class))
        .isEqualTo(8);
  }

  @Test
  void theCrewMemberReadsAboutTheirOwnCredentialAndAdminsSeeTheEmployeeNumber() {
    today(5);
    jobs.sendCredentialReminders();
    today(21);
    jobs.sendCredentialReminders();

    List<Map<String, Object>> own = reminders(T3_USER);
    assertThat((String) own.get(0).get("body"))
        .isEqualTo(
            "Sertifikat medis Anda berlaku sampai 2027-01-20. Segera perpanjang agar tetap bisa"
                + " ditugaskan.");
    assertThat((String) own.get(1).get("body"))
        .isEqualTo(
            "Sertifikat medis Anda sudah tidak berlaku sejak 2027-01-20. Anda tidak bisa"
                + " ditugaskan sampai kredensial diperbarui.");
    List<Map<String, Object>> admin = reminders(ADMIN);
    assertThat((String) admin.get(0).get("title"))
        .isEqualTo("Masa berlaku Sertifikat medis kru AD-1007");
    assertThat((String) admin.get(0).get("payload")).contains(t3MedicalId().toString());
    assertThat(admin)
        .allSatisfy(n -> assertThat((String) n.get("body")).doesNotContain(fullName("AD-1007")));
  }

  @Test
  void aRenewedCredentialStopsTheReminders() {
    today(5);
    assertThat(jobs.sendCredentialReminders()).contains(2);
    jdbc.update(
        "insert into crew_credentials (crew_member_id, type, valid_from, valid_until)"
            + " values (?, 'MEDICAL', date '2027-01-15', date '2028-01-15')",
        crewId(DemoDataConstants.T3_CREW));

    today(13);
    assertThat(jobs.sendCredentialReminders()).contains(0);
    today(21);
    assertThat(jobs.sendCredentialReminders()).contains(0);
    assertThat(reminders(T3_USER)).hasSize(1);
  }

  @Test
  void inactiveCrewGetNoReminders() {
    jdbc.update(
        "update crew_members set status = 'INACTIVE' where employee_no = ?",
        DemoDataConstants.T3_CREW);
    today(21);

    assertThat(jobs.sendCredentialReminders()).contains(0);
  }

  private String fullName(String employeeNo) {
    return jdbc.queryForObject(
        "select full_name from crew_members where employee_no = ?", String.class, employeeNo);
  }
}
