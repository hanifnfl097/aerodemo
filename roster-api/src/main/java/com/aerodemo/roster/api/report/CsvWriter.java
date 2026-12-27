package com.aerodemo.roster.api.report;

import java.util.List;
import java.util.stream.Collectors;

/**
 * One RFC 4180 row: cells joined by commas, ended by CRLF. A cell with a comma, quote, CR or LF is
 * quoted with its quotes doubled. A cell that a spreadsheet would run as a formula (it starts with
 * {@code = + - @}, tab or CR) gets a leading apostrophe first (ADR 0002 item 87).
 */
final class CsvWriter {

  private static final String FORMULA_STARTS = "=+-@\t\r";

  private CsvWriter() {}

  static String row(List<String> cells) {
    return cells.stream().map(CsvWriter::cell).collect(Collectors.joining(",", "", "\r\n"));
  }

  private static String cell(String value) {
    if (value == null || value.isEmpty()) {
      return "";
    }
    String text = FORMULA_STARTS.indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
    if (text.chars().anyMatch(c -> c == ',' || c == '"' || c == '\r' || c == '\n')) {
      return '"' + text.replace("\"", "\"\"") + '"';
    }
    return text;
  }
}
