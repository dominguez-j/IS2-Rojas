package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class PostgresFixtureTest {
  private static final String CONTAINER_ID = "a".repeat(64);

  @Test
  void firstImagePullProgressDoesNotContaminateContainerIdentityOrBlockCommand() throws Exception {
    assertThat(PostgresFixture.command(childCommand("pull"))).isEqualTo(CONTAINER_ID);
  }

  @Test
  void failedCommandIsRejectedEvenWhenStdoutContainsAContainerIdentity() throws Exception {
    var command = childCommand("fail");

    assertThatThrownBy(() -> PostgresFixture.command(command))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Docker test command failed; check local Docker availability");
  }

  @Test
  void unavailableExecutableIsReported() {
    assertThatThrownBy(() -> PostgresFixture.command("bis-nonexistent-test-executable"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Docker CLI is required for PostgreSQL tests")
        .hasCauseInstanceOf(java.io.IOException.class);
  }

  private static String[] childCommand(String mode) throws Exception {
    var executable = ProcessHandle.current().info().command().orElseThrow();
    var classes =
        Path.of(
            PostgresFixtureTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    return new String[] {
      executable, "-cp", classes.toString(), SimulatedDocker.class.getName(), mode
    };
  }

  public static final class SimulatedDocker {
    public static void main(String[] arguments) {
      // Exceed a pipe buffer to reproduce a verbose first image download, without Docker/network.
      for (int line = 0; line < 256; line++) {
        System.err.println("Pulling image layer ".repeat(256));
      }
      System.out.println("a".repeat(64));
      if ("fail".equals(arguments[0])) {
        System.exit(7);
      }
    }
  }
}
