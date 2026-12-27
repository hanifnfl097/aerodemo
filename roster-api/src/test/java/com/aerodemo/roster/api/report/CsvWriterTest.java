package com.aerodemo.roster.api.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** RFC 4180 rows with a guard against spreadsheet formulas (ADR 0002 item 87). */
class CsvWriterTest {

  @Test
  void plainCellsAreJoinedByCommasAndEndWithCrlf() {
    assertThat(CsvWriter.row(List.of("P2701-T1-1", "AD-1003", "330")))
        .isEqualTo("P2701-T1-1,AD-1003,330\r\n");
  }

  @Test
  void cellsWithCommaQuoteOrLineBreakAreQuotedAndQuotesDoubled() {
    assertThat(CsvWriter.row(List.of("a,b", "say \"hi\"", "two\nlines", "cr\rhere")))
        .isEqualTo("\"a,b\",\"say \"\"hi\"\"\",\"two\nlines\",\"cr\rhere\"\r\n");
  }

  @Test
  void nullAndEmptyCellsStayEmpty() {
    assertThat(CsvWriter.row(Arrays.asList(null, "", "x"))).isEqualTo(",,x\r\n");
  }

  @ParameterizedTest
  @ValueSource(strings = {"=1+1", "+62", "-5", "@SUM(A1)", "\tx"})
  void cellsThatASpreadsheetWouldRunAsAFormulaGetAQuotePrefix(String value) {
    assertThat(CsvWriter.row(List.of(value))).isEqualTo("'" + value + "\r\n");
  }

  @Test
  void aFormulaCellThatNeedsQuotingIsPrefixedInsideTheQuotes() {
    assertThat(CsvWriter.row(List.of("=A1,B1"))).isEqualTo("\"'=A1,B1\"\r\n");
    assertThat(CsvWriter.row(List.of("\rx"))).isEqualTo("\"'\rx\"\r\n");
  }

  @Test
  void hyphensAndDigitsInsideACellAreLeftAlone() {
    assertThat(CsvWriter.row(List.of("CGK-KNO-CGK", "2027-01-04 06:00")))
        .isEqualTo("CGK-KNO-CGK,2027-01-04 06:00\r\n");
  }
}
