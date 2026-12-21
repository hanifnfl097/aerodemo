package com.aerodemo.roster.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Value formatting of PRD 11 for message parameters and JSON numbers. */
public final class Fmt {

  private static final Locale ID = Locale.forLanguageTag("id");
  private static final DateTimeFormatter DATE_TIME =
      DateTimeFormatter.ofPattern("d MMM yyyy HH:mm z", ID);
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", ID);
  private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", ID);

  private Fmt() {}

  /** "10 jam 30 menit", "9 jam", "45 menit"; seconds are dropped. */
  public static String duration(Duration duration) {
    String sign = duration.isNegative() ? "-" : "";
    long minutes = Math.abs(duration.toMinutes());
    long hours = minutes / 60;
    long rest = minutes % 60;
    if (hours == 0) {
      return sign + rest + " menit";
    }
    return sign + hours + " jam" + (rest == 0 ? "" : " " + rest + " menit");
  }

  /** "5 Jan 2027 04:00 WIB" in the given zone. */
  public static String dateTime(Instant instant, ZoneId zone) {
    return DATE_TIME.format(instant.atZone(zone));
  }

  /** "5 Jan 2027". */
  public static String date(LocalDate date) {
    return DATE.format(date);
  }

  /** "Januari 2027". */
  public static String month(YearMonth month) {
    return MONTH.format(month);
  }

  /** Decimal hours for {@code actual} and {@code limit}: 14.5, 14, 1050. */
  public static BigDecimal hours(Duration duration) {
    BigDecimal hours =
        BigDecimal.valueOf(duration.toMinutes())
            .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP)
            .stripTrailingZeros();
    return hours.scale() < 0 ? hours.setScale(0) : hours;
  }

  /** Indonesian credential names (PRD 11 rule 4). */
  public static String credential(CredentialType type) {
    return switch (type) {
      case LICENSE -> "Lisensi";
      case MEDICAL -> "Medical";
      case RECURRENT_TRAINING -> "Pelatihan berkala";
      case SEP_TRAINING -> "Pelatihan SEP";
    };
  }

  public static String absence(AbsenceType type) {
    return switch (type) {
      case ANNUAL_LEAVE -> "cuti tahunan";
      case SICK -> "sakit";
      case TRAINING -> "pelatihan";
      case OTHER -> "absen";
    };
  }

  public static String position(Position position) {
    return switch (position) {
      case CAPTAIN -> "kapten";
      case FIRST_OFFICER -> "first officer";
      case PURSER -> "purser";
      case FLIGHT_ATTENDANT -> "pramugari/pramugara";
    };
  }

  /** {@code {windowText}} of R02 (PRD 11 rule 5). */
  public static String windowText(WeekMode mode) {
    return mode == WeekMode.ROLLING_7_DAYS ? "7 hari berurutan" : "satu minggu kalender";
  }
}
