package com.discordia.server.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Exchange y cola de los eventos de auditoría {@code moderation.message_deleted} que publica
 * Messaging Service al borrar un mensaje de canal.
 */
@ConfigurationProperties(prefix = "moderation.messaging-audit")
public record ModerationMessageDeletedProperties(String exchange, String routingKey, String queue) {

  public ModerationMessageDeletedProperties {
    exchange = blank(exchange) ? "messaging.moderation.events" : exchange;
    routingKey = blank(routingKey) ? "message.deleted" : routingKey;
    queue = blank(queue) ? "server.moderation.message-deleted.v1" : queue;
  }

  public String deadLetterQueue() {
    return queue + ".dlq";
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }
}
