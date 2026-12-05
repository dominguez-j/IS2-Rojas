package com.discordia.user.configuration.secrets;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class EnvironmentRabbitSecretVault implements RabbitSecretVault {
  private final RabbitSecretProperties properties;

  @Override
  public String outboxExchange() {
    String exchange = properties.exchange();
    return exchange == null || exchange.isBlank() ? "notifications.commands" : exchange;
  }

  @Override
  public long outboxPollIntervalMs() {
    Long interval = properties.pollIntervalMs();
    if (interval == null) return 1000;
    if (interval <= 0) throw new IllegalArgumentException("Invalid outbox polling interval");
    return interval;
  }
}
