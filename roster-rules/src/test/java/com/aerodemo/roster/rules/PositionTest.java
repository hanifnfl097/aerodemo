package com.aerodemo.roster.rules;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PositionTest {

  @ParameterizedTest
  @CsvSource({
    "CAPTAIN, COCKPIT",
    "FIRST_OFFICER, COCKPIT",
    "PURSER, CABIN",
    "FLIGHT_ATTENDANT, CABIN"
  })
  void eachPositionBelongsToItsRoleGroup(Position position, RoleGroup expected) {
    assertThat(position.roleGroup()).isEqualTo(expected);
  }

  @Test
  void positionsOfGroupListsExactlyTheGroupMembers() {
    assertThat(Position.ofGroup(RoleGroup.COCKPIT))
        .containsExactly(Position.CAPTAIN, Position.FIRST_OFFICER);
    assertThat(Position.ofGroup(RoleGroup.CABIN))
        .containsExactly(Position.PURSER, Position.FLIGHT_ATTENDANT);
  }

  @Test
  void enumValuesMatchPrdContract() {
    assertThat(RoleGroup.values()).extracting(Enum::name).containsExactly("COCKPIT", "CABIN");
    assertThat(CredentialType.values())
        .extracting(Enum::name)
        .containsExactly("LICENSE", "MEDICAL", "RECURRENT_TRAINING", "SEP_TRAINING");
    assertThat(AbsenceType.values())
        .extracting(Enum::name)
        .containsExactly("ANNUAL_LEAVE", "SICK", "TRAINING", "OTHER");
  }
}
