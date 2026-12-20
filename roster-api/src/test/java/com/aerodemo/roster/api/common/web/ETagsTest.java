package com.aerodemo.roster.api.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aerodemo.roster.api.common.error.ApiException;
import com.aerodemo.roster.api.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ETagsTest {

  @Test
  void formatsVersionAsQuotedETag() {
    assertThat(ETags.of(3)).isEqualTo("\"3\"");
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"3\"", "3", "W/\"3\"", " \"3\" "})
  void parsesStrongWeakAndBareVersions(String ifMatch) {
    assertThat(ETags.expectedVersion(ifMatch)).isEqualTo(3);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"  "})
  void missingHeaderIsPreconditionRequired(String ifMatch) {
    assertThatThrownBy(() -> ETags.expectedVersion(ifMatch))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> assertThat(e.code()).isEqualTo(ErrorCode.PRECONDITION_REQUIRED));
  }

  @ParameterizedTest
  @ValueSource(strings = {"*", "\"abc\"", "-1", "\"3\", \"4\"", "1234567890123456789"})
  void nonVersionIsAValidationError(String ifMatch) {
    assertThatThrownBy(() -> ETags.expectedVersion(ifMatch))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> {
              assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
              assertThat(e.issues())
                  .extracting(ApiException.IssueKey::field)
                  .containsExactly("If-Match");
            });
  }

  @Test
  void staleVersionConflictsWithCurrentVersion() {
    assertThatCode(() -> ETags.check(2, 2)).doesNotThrowAnyException();
    assertThatThrownBy(() -> ETags.check(1, 2))
        .isInstanceOfSatisfying(
            ApiException.class,
            e -> {
              assertThat(e.code()).isEqualTo(ErrorCode.VERSION_CONFLICT);
              assertThat(e.currentVersion()).isEqualTo(2);
            });
  }
}
