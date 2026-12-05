package com.discordia.user.adapter.out.persistence.avatar;

import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/** Owns one disposable database; never loads Compose, .env files or a user's database. */
final class PostgresFixture {
  private String containerId;
  private String jdbcUrl;

  void start() {
    containerId =
        command(
            "docker",
            "run",
            "--detach",
            "--rm",
            "--label",
            "avatar-test-fixture=true",
            "--publish",
            "127.0.0.1::5432",
            "--env",
            "POSTGRES_USER=avatar_test",
            "--env",
            "POSTGRES_PASSWORD=avatar_test",
            "--env",
            "POSTGRES_DB=avatar_test",
            "postgres:18-alpine");
    if (!containerId.matches("[0-9a-f]{64}")) {
      containerId = null;
      throw new IllegalStateException("Docker did not return a container identity");
    }
    try {
      String endpoint = command("docker", "port", containerId, "5432/tcp");
      if (!endpoint.matches("127\\.0\\.0\\.1:[0-9]+")) {
        throw new IllegalStateException("Test database must bind to loopback");
      }
      jdbcUrl = "jdbc:postgresql://" + endpoint + "/avatar_test";
      await()
          .atMost(Duration.ofSeconds(60))
          .pollInterval(Duration.ofMillis(200))
          .until(
              () -> {
                try (var connection =
                    DriverManager.getConnection(jdbcUrl, getUsername(), getPassword())) {
                  return connection.isValid(1);
                } catch (SQLException ignored) {
                  return false;
                }
              });
    } catch (RuntimeException failure) {
      stop();
      throw failure;
    }
  }

  void stop() {
    if (containerId != null) {
      command("docker", "rm", "--force", containerId);
      containerId = null;
    }
  }

  String getJdbcUrl() {
    return jdbcUrl;
  }

  String getUsername() {
    return "avatar_test";
  }

  String getPassword() {
    return "avatar_test";
  }

  static String command(String... arguments) {
    Process process = null;
    try {
      // Docker writes image-pull progress to stderr; stdout must contain only the result.
      // Discard progress instead of leaving an unread pipe that could block a first pull.
      process =
          new ProcessBuilder(arguments).redirectError(ProcessBuilder.Redirect.DISCARD).start();
      if (!process.waitFor(90, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Docker test command timed out");
      }
      if (process.exitValue() != 0) {
        throw new IllegalStateException(
            "Docker test command failed; check local Docker availability");
      }
      return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
    } catch (IOException failure) {
      throw new IllegalStateException("Docker CLI is required for PostgreSQL tests", failure);
    } catch (InterruptedException failure) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Docker test command interrupted", failure);
    } finally {
      if (process != null && process.isAlive()) {
        process.destroyForcibly();
      }
    }
  }
}
