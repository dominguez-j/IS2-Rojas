package com.discordia.gateway;

import org.springframework.test.context.DynamicPropertyRegistry;

public final class TestJwtKeys {

  public static final String JWT_SECRET = "test-discordia-jwt-secret-change-me-32bytes";
  public static final String INTERNAL_IDENTITY_SECRET =
      "test-internal-identity-secret-change-me-32bytes";

  private TestJwtKeys() {}

  public static void register(DynamicPropertyRegistry registry) {
    registry.add("DISCORDIA_JWT_SECRET", () -> JWT_SECRET);
    registry.add("INTERNAL_IDENTITY_SECRET", () -> INTERNAL_IDENTITY_SECRET);
    registry.add("SESSIONS_EXCHANGE", () -> "notifications.commands");
    registry.add("SESSION_REVOCATION_QUEUE", () -> "gateway.auth.sessions.revoke.v2");
    registry.add("SESSION_REVOCATION_ROUTING_KEY", () -> "auth.sessions.revoke.v2");
    registry.add("REDIS_URL", () -> "redis://localhost:6379");
    registry.add("RABBITMQ_URL", () -> "amqp://localhost:5672");
    registry.add("USERS_SERVICE_URI", () -> "http://localhost:18081");
    registry.add("SERVERS_SERVICE_URI", () -> "http://localhost:18082");
    registry.add("USERS_IDENTITY_URI", () -> "http://localhost:18081");
    registry.add("MESSAGING_WS_URI", () -> "ws://localhost:18083");
    registry.add("MESSAGING_SERVICE_URI", () -> "http://localhost:18083");
    registry.add("PAYMENTS_SERVICE_URI", () -> "http://localhost:18084");
  }
}
