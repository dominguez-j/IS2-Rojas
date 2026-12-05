package com.discordia.user.adapter.out.persistence.avatar;

import static org.awaitility.Awaitility.await;

import com.rabbitmq.client.ConnectionFactory;
import java.time.Duration;

/** Broker descartable propio de la prueba, sin Compose, colas externas ni volúmenes. */
final class LavinFixture implements AutoCloseable {
  private String containerId;
  private int port;

  void start() {
    containerId =
        PostgresFixture.command(
            "docker",
            "run",
            "--detach",
            "--rm",
            "--label",
            "avatar-test-fixture=true",
            "--publish",
            "127.0.0.1::5672",
            "cloudamqp/lavinmq:2.0.0@sha256:63d8fdaead893fc19feaeefca2562da44d4acf84c3d2cf654e682d16a147191a");
    if (!containerId.matches("[0-9a-f]{64}")) {
      containerId = null;
      throw new IllegalStateException("Docker did not return a test broker identity");
    }
    try {
      String endpoint = PostgresFixture.command("docker", "port", containerId, "5672/tcp");
      if (!endpoint.matches("127\\.0\\.0\\.1:[0-9]+"))
        throw new IllegalStateException("Test broker must bind to loopback");
      port = Integer.parseInt(endpoint.substring(endpoint.indexOf(':') + 1));
      var connections = new ConnectionFactory();
      connections.setHost("127.0.0.1");
      connections.setPort(port);
      connections.setConnectionTimeout(1000);
      await()
          .atMost(Duration.ofSeconds(60))
          .pollInterval(Duration.ofMillis(200))
          .until(
              () -> {
                try (var connection = connections.newConnection()) {
                  return connection.isOpen();
                } catch (Exception starting) {
                  return false;
                }
              });
    } catch (RuntimeException failure) {
      close();
      throw failure;
    }
  }

  int port() {
    return port;
  }

  @Override
  public void close() {
    if (containerId != null) {
      PostgresFixture.command("docker", "rm", "--force", containerId);
      containerId = null;
    }
  }
}
