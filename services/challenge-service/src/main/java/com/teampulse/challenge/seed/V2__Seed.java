package com.teampulse.challenge.seed;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
    LocalDate today = LocalDate.now(ZoneOffset.UTC);
    insert(connection, WINTER_RUN, "Winter run", "RUN", today.minusDays(7), today.plusDays(21));
    insert(connection, SPRING_HIKE, "Spring hike", "HIKE", today.plusDays(30), today.plusDays(60));
    insert(
        connection,
        LAST_YEAR,
        "Last year cycle",
        "CYCLE",
        today.minusYears(1).minusMonths(6),
        today.minusYears(1));
  }

  private static void insert(
      Connection connection, UUID id, String title, String activity, LocalDate start, LocalDate end)
      throws Exception {
    try (PreparedStatement statement =
        connection.prepareStatement(
            """
            INSERT INTO challenges (id, title, activity_type, start_date, end_date)
            VALUES (?, ?, ?, ?, ?)
            """)) {
      statement.setObject(1, id);
      statement.setString(2, title);
      statement.setString(3, activity);
      statement.setDate(4, Date.valueOf(start));
      statement.setDate(5, Date.valueOf(end));
      statement.executeUpdate();
    }
  }
}
