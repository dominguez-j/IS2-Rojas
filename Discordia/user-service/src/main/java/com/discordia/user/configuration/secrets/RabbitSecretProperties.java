package com.discordia.user.configuration.secrets;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "outbox")
public record RabbitSecretProperties(String exchange, Long pollIntervalMs) {}
