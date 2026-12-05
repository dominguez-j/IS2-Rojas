package com.discordia.server.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Bajas de archivos de emojis: dónde se piden al servicio de imágenes (BIS) y la cola propia donde
 * llegan sus confirmaciones. Los exchanges son de BIS.
 */
@ConfigurationProperties(prefix = "emojis.deletion")
public record EmojiDeletionProperties(
    String commandsExchange,
    String routingKey,
    String eventsExchange,
    String completedRoutingKey,
    String queue) {

  public EmojiDeletionProperties {
    commandsExchange = blank(commandsExchange) ? "emoji.commands" : commandsExchange;
    routingKey = blank(routingKey) ? "emoji.delete.v1" : routingKey;
    eventsExchange = blank(eventsExchange) ? "emoji.events" : eventsExchange;
    completedRoutingKey = blank(completedRoutingKey) ? "emoji.deleted.v1" : completedRoutingKey;
    queue = blank(queue) ? "server.emoji.deleted.v1" : queue;
  }

  public String deadLetterQueue() {
    return queue + ".dlq";
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }
}
