package com.discordia.server.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cola propia donde llegan los resultados de validación de emojis que publica BIS. */
@ConfigurationProperties(prefix = "emojis.validation")
public record EmojiValidationProperties(String exchange, String routingKey, String queue) {

  public EmojiValidationProperties {
    exchange = blank(exchange) ? "emoji.events" : exchange;
    routingKey = blank(routingKey) ? "emoji.validated.v1" : routingKey;
    queue = blank(queue) ? "server.emoji.validated.v1" : queue;
  }

  public String deadLetterQueue() {
    return queue + ".dlq";
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }
}
