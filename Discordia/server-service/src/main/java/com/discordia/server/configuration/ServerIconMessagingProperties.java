package com.discordia.server.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Mensajería de íconos de servidor con el servicio de imágenes (BIS): sus exchanges, las colas
 * propias donde llegan la validación, la miniatura y la confirmación de bajas, y la ruta por la que
 * se piden las bajas. Los exchanges son de BIS.
 */
@ConfigurationProperties(prefix = "server-icons.messaging")
public record ServerIconMessagingProperties(
    String eventsExchange,
    String commandsExchange,
    String validatedRoutingKey,
    String thumbnailRoutingKey,
    String deletedRoutingKey,
    String deleteRoutingKey,
    String validationQueue,
    String thumbnailQueue,
    String deletionQueue) {

  public ServerIconMessagingProperties {
    eventsExchange = or(eventsExchange, "server-icon.events");
    commandsExchange = or(commandsExchange, "server-icon.commands");
    validatedRoutingKey = or(validatedRoutingKey, "server-icon.validated.v1");
    thumbnailRoutingKey = or(thumbnailRoutingKey, "server-icon.thumbnail.completed.v1");
    deletedRoutingKey = or(deletedRoutingKey, "server-icon.deleted.v1");
    deleteRoutingKey = or(deleteRoutingKey, "server-icon.delete.v1");
    validationQueue = or(validationQueue, "server.server-icon.validated.v1");
    thumbnailQueue = or(thumbnailQueue, "server.server-icon.thumbnail.v1");
    deletionQueue = or(deletionQueue, "server.server-icon.deleted.v1");
  }

  public static String deadLetter(String queue) {
    return queue + ".dlq";
  }

  private static String or(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }
}
