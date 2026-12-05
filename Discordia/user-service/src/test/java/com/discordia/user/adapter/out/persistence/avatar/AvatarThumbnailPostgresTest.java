package com.discordia.user.adapter.out.persistence.avatar;

import static org.assertj.core.api.Assertions.*;

import java.sql.*;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Ejecuta V22 sobre PostgreSQL descartable y comprueba las combinaciones terminales. */
class AvatarThumbnailPostgresTest {
  private static final PostgresFixture POSTGRES = new PostgresFixture();
  private static UUID uploadId;

  @BeforeAll
  static void start() throws SQLException {
    POSTGRES.start();
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .target("21")
        .load()
        .migrate();
    try (var connection = connect();
        var statement = connection.createStatement()) {
      statement.executeUpdate(
          "INSERT INTO users(username,email,created_at) VALUES ('thumbtest','thumb@example.test',now())");
    }
    uploadId = createUpload(1);
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .load()
        .migrate();
  }

  @AfterAll
  static void stop() {
    POSTGRES.stop();
  }

  @BeforeEach
  void clearThumbnail() throws SQLException {
    try (var connection = connect();
        var statement = connection.createStatement()) {
      statement.executeUpdate("DELETE FROM avatar_thumbnails");
    }
  }

  @Test
  void acceptsAvailableFailedAndInvalidatedTerminalRows() throws SQLException {
    UUID failedUploadId = createUpload(2, "EXPIRED");
    UUID invalidatedUploadId = createUpload(3, "EXPIRED");
    insert(
        uploadId,
        "AVAILABLE",
        "test-validated",
        "thumbnails/" + uploadId + ".webp",
        7L,
        "image/webp",
        3844L,
        192,
        256,
        null,
        null);
    insert(
        failedUploadId, "FAILED", null, null, null, null, null, null, null, "INVALID_OUTPUT", null);
    insert(
        invalidatedUploadId,
        "INVALIDATED",
        "test-validated",
        "thumbnails/" + invalidatedUploadId + ".webp",
        7L,
        "image/webp",
        3844L,
        192,
        256,
        null,
        Timestamp.from(java.time.Instant.now()));
    try (var connection = connect();
        var query =
            connection.prepareStatement(
                "SELECT status,invalidated_at FROM avatar_thumbnails WHERE upload_id=?")) {
      query.setObject(1, invalidatedUploadId);
      try (var result = query.executeQuery()) {
        assertThat(result.next()).isTrue();
        assertThat(result.getString(1)).isEqualTo("INVALIDATED");
        assertThat(result.getTimestamp(2)).isNotNull();
      }
    }
  }

  @ParameterizedTest
  @CsvSource({
    "AVAILABLE,test-validated,,7,image/webp,3844,192,256,,",
    "AVAILABLE,test-validated,thumbnails/x.webp,,image/webp,3844,192,256,,",
    "AVAILABLE,test-validated,thumbnails/x.webp,7,image/png,3844,192,256,,",
    "AVAILABLE,test-validated,thumbnails/x.webp,7,image/webp,0,192,256,,",
    "AVAILABLE,test-validated,thumbnails/x.webp,7,image/webp,300001,192,256,,",
    "AVAILABLE,test-validated,thumbnails/x.webp,7,image/webp,3844,257,256,,",
    "AVAILABLE,test-validated,thumbnails/x.webp,7,image/webp,3844,192,256,INVALID_OUTPUT,",
    "FAILED,,,,,,,,\"INVALID_OUTPUT\",",
    "FAILED,test-validated,thumbnails/x.webp,7,image/webp,3844,192,256,,",
    "FAILED,,,,,,,,UNKNOWN_REASON,",
    "INVALIDATED,test-validated,thumbnails/x.webp,7,image/webp,3844,192,256,,"
  })
  void rejectsInconsistentOrOutOfRangeRows(
      String status,
      String bucket,
      String object,
      Long generation,
      String contentType,
      Long size,
      Integer width,
      Integer height,
      String reason,
      Timestamp invalidatedAt) {
    assertThatThrownBy(
            () ->
                insert(
                    uploadId,
                    status,
                    bucket,
                    object == null ? null : object.replace("x", uploadId.toString()),
                    generation,
                    contentType,
                    size,
                    width,
                    height,
                    reason,
                    invalidatedAt))
        .isInstanceOf(SQLException.class)
        .satisfies(
            failure -> assertThat(((SQLException) failure).getSQLState()).isEqualTo("23514"));
  }

  @Test
  void inboxRequiresAnExistingUpload() {
    assertThatThrownBy(
            () ->
                insertInbox(
                    UUID.randomUUID(), UUID.randomUUID(), Timestamp.from(java.time.Instant.now())))
        .isInstanceOf(SQLException.class)
        .satisfies(
            failure -> assertThat(((SQLException) failure).getSQLState()).isEqualTo("23503"));
  }

  private static UUID createUpload(int requestSequence) throws SQLException {
    return createUpload(requestSequence, "VALID");
  }

  private static UUID createUpload(int requestSequence, String status) throws SQLException {
    UUID id = UUID.randomUUID();
    try (var connection = connect();
        var insert =
            connection.prepareStatement(
                """
        INSERT INTO avatar_uploads(upload_id,username,request_sequence,content_type,pending_bucket,
          pending_object,requested_at,url_expires_at,confirmation_deadline,status)
        VALUES (?,'thumbtest',?,'image/png','test-pending',?,now(),now()+interval '5 minutes',now()+interval '1 day',?)
        """)) {
      insert.setObject(1, id);
      insert.setInt(2, requestSequence);
      insert.setString(3, "pending/" + id);
      insert.setString(4, status);
      insert.executeUpdate();
    }
    return id;
  }

  private static void insert(
      UUID upload,
      String status,
      String bucket,
      String object,
      Long generation,
      String contentType,
      Long size,
      Integer width,
      Integer height,
      String reason,
      Timestamp invalidatedAt)
      throws SQLException {
    try (var connection = connect();
        var statement =
            connection.prepareStatement(
                """
        INSERT INTO avatar_thumbnails(upload_id,status,thumbnail_bucket,thumbnail_object,
          thumbnail_generation,content_type,size_bytes,width,height,failure_reason,completed_at,invalidated_at)
        VALUES (?,?,?,?,?,?,?,?,?,?,now(),?)
        """)) {
      statement.setObject(1, upload);
      statement.setString(2, status);
      statement.setString(3, bucket);
      statement.setString(4, object);
      statement.setObject(5, generation);
      statement.setString(6, contentType);
      statement.setObject(7, size);
      statement.setObject(8, width);
      statement.setObject(9, height);
      statement.setString(10, reason);
      statement.setTimestamp(11, invalidatedAt);
      statement.executeUpdate();
    }
  }

  private static void insertInbox(UUID eventId, UUID upload, Timestamp processedAt)
      throws SQLException {
    try (var connection = connect();
        var statement =
            connection.prepareStatement(
                "INSERT INTO avatar_thumbnail_inbox(event_id,upload_id,processed_at) VALUES (?,?,?)")) {
      statement.setObject(1, eventId);
      statement.setObject(2, upload);
      statement.setTimestamp(3, processedAt);
      statement.executeUpdate();
    }
  }

  private static Connection connect() throws SQLException {
    return DriverManager.getConnection(
        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
  }
}
