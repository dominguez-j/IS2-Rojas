package com.discordia.user.configuration.secrets;

/** Shared outbox settings; Spring Boot manages the broker connection and its credentials. */
public interface RabbitSecretVault {
  String outboxExchange();

  long outboxPollIntervalMs();
}
