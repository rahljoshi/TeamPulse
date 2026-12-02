package com.teampulse.habit.seed;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V2__Seed extends BaseJavaMigration {

  @Override
  public void migrate(Context context) throws Exception {
    Connection connection = context.getConnection();
    try (Statement statement = connection.createStatement()) {
      statement.execute("SET search_path TO habit");
    }
    insert(
        connection,
        SeedIds.MORNING_RUN,
        SeedIds.ALPHA1,
        SeedIds.TEAM_ALPHA,
        "Morning run",
        "RUN",
        "PRIVATE",
        3,
        OffsetDateTime.of(2026, 1, 10, 12, 0, 0, 0, ZoneOffset.UTC),
        false);
    insert(
        connection,
        SeedIds.TEAM_STRETCH,
        SeedIds.ALPHA1,
        SeedIds.TEAM_ALPHA,
        "Team stretch",
        "STRETCH",
        "TEAM",
        2,
        OffsetDateTime.of(2026, 2, 1, 12, 0, 0, 0, ZoneOffset.UTC),
        false);
    insert(
        connection,
        SeedIds.SECRET_JOURNAL,
        SeedIds.ALPHA2,
        SeedIds.TEAM_ALPHA,
        "Secret journal",
        "JOURNAL",
        "PRIVATE",
        4,
        OffsetDateTime.of(2026, 1, 20, 12, 0, 0, 0, ZoneOffset.UTC),
        false);
    insert(
        connection,
        SeedIds.ALPHA_WALK,
        SeedIds.ALPHA2,
        SeedIds.TEAM_ALPHA,
        "Alpha walk",
        "WALK",
        "TEAM",
        5,
        OffsetDateTime.of(2026, 3, 1, 12, 0, 0, 0, ZoneOffset.UTC),
        false);
    insert(
        connection,
        SeedIds.MANAGER_NOTES,
        SeedIds.MANAGER_ALPHA,
        SeedIds.TEAM_ALPHA,
        "Manager notes",
        "NOTES",
        "PRIVATE",
        1,
        OffsetDateTime.of(2026, 1, 5, 12, 0, 0, 0, ZoneOffset.UTC),
        false);
    insert(
        connection,
        SeedIds.OLD_CYCLE,
        SeedIds.ALPHA1,
        SeedIds.TEAM_ALPHA,
        "Old cycle",
        "CYCLE",
        "PRIVATE",
        1,
        OffsetDateTime.of(2025, 12, 1, 12, 0, 0, 0, ZoneOffset.UTC),
        true);
    insert(
        connection,
        SeedIds.BETA_HIKE,
        SeedIds.BETA1,
        SeedIds.TEAM_BETA,
        "Beta hike",
        "HIKE",
        "TEAM",
        1,
        OffsetDateTime.of(2026, 5, 1, 12, 0, 0, 0, ZoneOffset.UTC),
        false);
  }

  private static void insert(
      Connection connection,
      UUID id,
      UUID ownerId,
      UUID teamId,
      String title,
      String activityType,
      String visibility,
      int targetPerWeek,
      OffsetDateTime createdAt,
      boolean archived)
      throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement(
            """
            INSERT INTO habits
              (id, owner_id, team_id, title, activity_type, visibility, target_per_week, created_at, archived)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """)) {
      statement.setObject(1, id);
      statement.setObject(2, ownerId);
      statement.setObject(3, teamId);
      statement.setString(4, title);
      statement.setString(5, activityType);
      statement.setString(6, visibility);
      statement.setInt(7, targetPerWeek);
      statement.setObject(8, createdAt);
      statement.setBoolean(9, archived);
      statement.executeUpdate();
    }
  }
}
