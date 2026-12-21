package com.aerodemo.roster.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * PRD 11 "Tes katalog": every code of the table has a template, every placeholder of a template is
 * among the parameters its rule provides, and no template exists without a code.
 */
class MessageCatalogTest {

  /** Codes of PRD 11 with the parameters their rules put into {@link Violation#params()}. */
  static final Map<String, Set<String>> PARAMS =
      Map.ofEntries(
          Map.entry("FLIGHT_TIME_24H_EXCEEDED", Set.of("crew", "actual", "limit", "from", "to")),
          Map.entry(
              "FLIGHT_TIME_7D_EXCEEDED",
              Set.of("crew", "actual", "limit", "windowText", "from", "to")),
          Map.entry("FLIGHT_TIME_MONTH_EXCEEDED", Set.of("crew", "actual", "limit", "month")),
          Map.entry(
              "FLIGHT_TIME_YEAR_EXCEEDED", Set.of("crew", "actual", "limit", "year", "baseline")),
          Map.entry("FDP_EXCEEDED", Set.of("crew", "actual", "limit", "date", "report", "release")),
          Map.entry("REST_TOO_SHORT", Set.of("crew", "actual", "limit", "release", "nextReport")),
          Map.entry(
              "REDUCED_REST_USED", Set.of("crew", "actual", "limit", "standard", "compensatory")),
          Map.entry("COMPENSATORY_REST_MISSING", Set.of("crew", "actual", "limit")),
          Map.entry("WEEKLY_REST_MISSING", Set.of("crew", "actual", "limit", "from", "to")),
          Map.entry("QUALIFICATION_MISSING", Set.of("crew", "aircraft", "date", "pairing")),
          Map.entry(
              "CREDENTIAL_EXPIRED",
              Set.of("crew", "credential", "pairing", "validUntil", "pairingEnd")),
          Map.entry(
              "CREDENTIAL_EXPIRING_SOON",
              Set.of("crew", "credential", "pairing", "validUntil", "days")),
          Map.entry("ABSENCE_CONFLICT", Set.of("crew", "absenceType", "from", "to", "pairing")),
          Map.entry("ASSIGNMENT_OVERLAP", Set.of("crew", "pairing", "otherPairing")),
          Map.entry("CREW_INACTIVE", Set.of("crew")),
          Map.entry("POSITION_MISMATCH", Set.of("crew", "crewPosition", "position")),
          Map.entry("BASE_MISMATCH", Set.of("crew", "crewBase", "pairing", "pairingBase")),
          Map.entry("COMPLEMENT_INCOMPLETE", Set.of("pairing", "assigned", "required", "position")),
          Map.entry("SLOT_OUT_OF_RANGE", Set.of("slotNo", "position", "pairing", "required")),
          Map.entry(
              "LIMIT_NEARLY_REACHED",
              Set.of("crew", "actual", "limit", "percent", "scope", "ruleId")));

  private final MessageCatalog catalog = MessageCatalog.load();

  @Test
  void everyCodeHasATemplateAndNoTemplateLacksACode() {
    assertThat(catalog.codes()).isEqualTo(new java.util.TreeSet<>(PARAMS.keySet()));
  }

  @Test
  void everyPlaceholderIsAProvidedParameter() {
    PARAMS.forEach(
        (code, params) -> assertThat(params).as(code).containsAll(catalog.placeholders(code)));
  }

  @Test
  void rendersNamedPlaceholders() {
    assertThat(
            catalog.render(
                "CREW_INACTIVE", Map.of("crew", "Budi Santoso (AD-1003)", "unused", "x")))
        .isEqualTo(
            "Budi Santoso (AD-1003) berstatus tidak aktif dan tidak dapat ditugaskan (R13).");
  }

  @Test
  void aMissingParameterOrTemplateFailsLoudly() {
    assertThatThrownBy(() -> catalog.render("CREW_INACTIVE", Map.of()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("crew");
    assertThatThrownBy(() -> new MessageCatalog(new Properties()).template("CREW_INACTIVE"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void replacementTextIsTakenLiterally() {
    assertThat(catalog.render("CREW_INACTIVE", Map.of("crew", "A$1 \\ B")))
        .startsWith("A$1 \\ B berstatus");
  }
}
