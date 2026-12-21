package com.aerodemo.roster.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.aerodemo.roster.rules.testing.Wib;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

/** Formatting rules of PRD 11. */
class FmtTest {

  @Test
  void durationsDropZeroParts() {
    assertThat(Fmt.duration(Duration.ofMinutes(630))).isEqualTo("10 jam 30 menit");
    assertThat(Fmt.duration(Duration.ofHours(9))).isEqualTo("9 jam");
    assertThat(Fmt.duration(Duration.ofMinutes(45))).isEqualTo("45 menit");
    assertThat(Fmt.duration(Duration.ZERO)).isEqualTo("0 menit");
    assertThat(Fmt.duration(Duration.ofMinutes(-60))).isEqualTo("-1 jam");
  }

  @Test
  void timesAreWrittenInTheCalendarZone() {
    assertThat(Fmt.dateTime(Wib.jan(5, 4, 0), Wib.ZONE)).isEqualTo("5 Jan 2027 04:00 WIB");
    assertThat(Fmt.date(LocalDate.of(2027, 8, 17))).isEqualTo("17 Agu 2027");
    assertThat(Fmt.month(YearMonth.of(2027, 1))).isEqualTo("Januari 2027");
  }

  @Test
  void hoursAreDecimalWithoutTrailingZeros() {
    assertThat(Fmt.hours(Duration.ofMinutes(870))).hasToString("14.5");
    assertThat(Fmt.hours(Duration.ofHours(14))).hasToString("14");
    assertThat(Fmt.hours(Duration.ofHours(1050))).hasToString("1050");
    assertThat(Fmt.hours(Duration.ofMinutes(541))).hasToString("9.02");
  }

  @Test
  void namesAreIndonesian() {
    assertThat(Fmt.credential(CredentialType.LICENSE)).isEqualTo("Lisensi");
    assertThat(Fmt.credential(CredentialType.MEDICAL)).isEqualTo("Medical");
    assertThat(Fmt.credential(CredentialType.RECURRENT_TRAINING)).isEqualTo("Pelatihan berkala");
    assertThat(Fmt.credential(CredentialType.SEP_TRAINING)).isEqualTo("Pelatihan SEP");
    assertThat(Fmt.absence(AbsenceType.SICK)).isEqualTo("sakit");
    assertThat(Fmt.absence(AbsenceType.TRAINING)).isEqualTo("pelatihan");
    assertThat(Fmt.absence(AbsenceType.OTHER)).isEqualTo("absen");
    assertThat(Fmt.position(Position.PURSER)).isEqualTo("purser");
    assertThat(Fmt.windowText(WeekMode.ROLLING_7_DAYS)).isEqualTo("7 hari berurutan");
    assertThat(Fmt.windowText(WeekMode.CALENDAR_WEEK)).isEqualTo("satu minggu kalender");
  }
}
