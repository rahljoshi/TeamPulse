package com.teampulse.identity.seed;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

public class V2__Seed extends BaseJavaMigration {

  @Override
  public void migrate(Context context) throws Exception {
    String hash = new BCryptPasswordEncoder().encode(SeedCredentials.PASSWORD);
    Connection connection = context.getConnection();
    try (Statement statement = connection.createStatement()) {
      statement.execute("SET search_path TO identity");
    }
    insertTeam(connection, SeedCatalog.TEAM_ALPHA, "Alpha");
    insertTeam(connection, SeedCatalog.TEAM_BETA, "Beta");
    insertTeam(connection, SeedCatalog.TEAM_TINY, "Tiny");

    insertUser(connection, 1, SeedCatalog.ADMIN_EMAIL, hash, "Admin User", "ADMIN", null);
    insertUser(
        connection,
        2,
        SeedCatalog.MANAGER_ALPHA_EMAIL,
        hash,
        "Avery Alpha",
        "MANAGER",
        SeedCatalog.TEAM_ALPHA);
    insertUser(
        connection,
        3,
        SeedCatalog.MANAGER_BETA_EMAIL,
        hash,
        "Blair Beta",
        "MANAGER",
        SeedCatalog.TEAM_BETA);
    for (int n = 1; n <= 6; n++) {
      insertUser(
          connection,
          10 + n,
          "alpha" + n + "@teampulse.local",
          hash,
          "Alpha " + n,
          "EMPLOYEE",
          SeedCatalog.TEAM_ALPHA);
      insertUser(
          connection,
          20 + n,
          "beta" + n + "@teampulse.local",
          hash,
          "Beta " + n,
          "EMPLOYEE",
          SeedCatalog.TEAM_BETA);
    }
    for (int n = 1; n <= 3; n++) {
      insertUser(
          connection,
          30 + n,
          "tiny" + n + "@teampulse.local",
          hash,
          "Tiny " + n,
          "EMPLOYEE",
          SeedCatalog.TEAM_TINY);
    }
    assignManager(connection, SeedCatalog.TEAM_ALPHA, SeedCatalog.userId(2));
    assignManager(connection, SeedCatalog.TEAM_BETA, SeedCatalog.userId(3));
  }

  private static void insertTeam(Connection connection, UUID id, String name) throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement("INSERT INTO teams (id, name) VALUES (?, ?)")) {
      statement.setObject(1, id);
      statement.setString(2, name);
      statement.executeUpdate();
    }
  }

  private static void insertUser(
      Connection connection,
      int id,
      String email,
      String hash,
      String displayName,
      String role,
      UUID teamId)
      throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement(
            "INSERT INTO users (id, email, password_hash, display_name, role, team_id) VALUES (?, ?, ?, ?, ?, ?)")) {
      statement.setObject(1, SeedCatalog.userId(id));
      statement.setString(2, email);
      statement.setString(3, hash);
      statement.setString(4, displayName);
      statement.setString(5, role);
      statement.setObject(6, teamId);
      statement.executeUpdate();
    }
  }

  private static void assignManager(Connection connection, UUID teamId, UUID managerId)
      throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement("UPDATE teams SET manager_id = ? WHERE id = ?")) {
      statement.setObject(1, managerId);
      statement.setObject(2, teamId);
      statement.executeUpdate();
    }
  }
}
