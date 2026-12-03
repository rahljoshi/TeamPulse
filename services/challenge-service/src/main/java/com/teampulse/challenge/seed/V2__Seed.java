package com.teampulse.challenge.seed;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.UUID;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V2__Seed extends BaseJavaMigration {

  static final UUID WINTER_RUN = UUID.fromString("30000000-0000-4000-8000-000000000001");
  static final UUID SPRING_HIKE = UUID.fromString("30000000-0000-4000-8000-000000000002");
  static final UUID LAST_YEAR = UUID.fromString("30000000-0000-4000-8000-000000000003");

  @Override
  public void migrate(Context context) throws Exception {
    Connection connection = context.getConnection();
    try (Statement statement = connection.createStatement()) {
      statement.execute("SET search_path TO challenge");
    }
    insert(connection, WINTER_RUN, "Winter run", "RUN", "2026-01-01", "2026-12-31");
    insert(connection, SPRING_HIKE, "Spring hike", "HIKE", "2027-03-01", "2027-03-31");
    insert(connection, LAST_YEAR, "Last year cycle", "CYCLE", "2025-01-01", "2025-06-01");
  }

  private static void insert(
      Connection connection, UUID id, String title, String activity, String start, String end)
      throws Exception {
    try (PreparedStatement statement =
        connection.prepareStatement(
            """
            INSERT INTO challenges (id, title, activity_type, start_date, end_date)
            VALUES (?, ?, ?, ?::date, ?::date)
            """)) {
      statement.setObject(1, id);
      statement.setString(2, title);
      statement.setString(3, activity);
      statement.setString(4, start);
      statement.setString(5, end);
      statement.executeUpdate();
    }
  }
}
