package com.aerodemo.roster.testsupport;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** Empties every application table between tests; the Flyway history stays. */
public final class DatabaseCleaner {

  private final JdbcTemplate jdbc;

  public DatabaseCleaner(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public void truncateAll() {
    List<String> tables =
        jdbc.queryForList(
            """
            select tablename from pg_tables
            where schemaname = 'public' and tablename <> 'flyway_schema_history'
            """,
            String.class);
    if (!tables.isEmpty()) {
      jdbc.execute("TRUNCATE TABLE " + String.join(", ", tables) + " CASCADE");
    }
  }
}
