package com.discordia.user.adapter.out.persistence.avatar;

import static org.assertj.core.api.Assertions.*;

import java.sql.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Ejecuta V21 y sus restricciones sobre PostgreSQL descartable, nunca sobre una base existente. */
class AvatarCropPostgresTest {
  private static final PostgresFixture POSTGRES = new PostgresFixture();
  private static UUID id;

  @BeforeAll
  static void start() throws SQLException {
    POSTGRES.start();
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .target("20")
        .load()
        .migrate();
    id = UUID.randomUUID();
    try (var connection = connect();
        var statement = connection.createStatement()) {
      statement.executeUpdate(
          "INSERT INTO users(username,email,created_at) VALUES ('croptest','crop@example.test',now())");
      try (var insert =
          connection.prepareStatement(
              """
          INSERT INTO avatar_uploads(upload_id,username,request_sequence,content_type,pending_bucket,
            pending_object,requested_at,url_expires_at,confirmation_deadline,status)
          VALUES (?,'croptest',1,'image/png','test-pending',?,now(),now()+interval '5 minutes',now()+interval '1 day','UNCONFIRMED')
          """)) {
        insert.setObject(1, id);
        insert.setString(2, "pending/" + id);
        insert.executeUpdate();
      }
    }
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .load()
        .migrate();
  }

  @AfterAll
  static void stop() {
    POSTGRES.stop();
  }

  @Test
  void preservesExistingUploadAndAllowsAbsentAndMaximumCrop() throws SQLException {
    update(null, null, null, null, null);
    update(100000, 100000, 5000, 5000, 10000);
    try (var connection = connect();
        var query =
            connection.prepareStatement(
                "SELECT crop_radius FROM avatar_uploads WHERE upload_id=?")) {
      query.setObject(1, id);
      try (var result = query.executeQuery()) {
        assertThat(result.next()).isTrue();
        assertThat(result.getInt(1)).isEqualTo(10000);
      }
    }
    update(1, 1, 5000, 5000, 10000);
  }

  @ParameterizedTest
  @CsvSource({
    "100,,5000,5000,10000",
    "100001,100,5000,5000,100",
    "100,100,0,5000,10000",
    "100,100,5000,0,10000",
    "100,100,10001,5000,1",
    "100,100,5000,5000,0"
  })
  void databaseRejectsPartialOrInvalidCrop(Integer w, Integer h, Integer x, Integer y, Integer r) {
    assertThatThrownBy(() -> update(w, h, x, y, r))
        .isInstanceOf(SQLException.class)
        .satisfies(
            failure -> assertThat(((SQLException) failure).getSQLState()).isEqualTo("23514"));
  }

  private static void update(Integer w, Integer h, Integer x, Integer y, Integer r)
      throws SQLException {
    try (var connection = connect();
        var statement =
            connection.prepareStatement(
                """
        UPDATE avatar_uploads SET crop_width=?,crop_height=?,crop_center_x=?,crop_center_y=?,crop_radius=?
        WHERE upload_id=?
        """)) {
      statement.setObject(1, w);
      statement.setObject(2, h);
      statement.setObject(3, x);
      statement.setObject(4, y);
      statement.setObject(5, r);
      statement.setObject(6, id);
      statement.executeUpdate();
    }
  }

  private static Connection connect() throws SQLException {
    return DriverManager.getConnection(
        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
  }
}
