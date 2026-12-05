package com.discordia.server.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "server-events.authorization")
public record AuthorizationEventsProperties(String exchange, String routingKey) {

  public AuthorizationEventsProperties {
    if (exchange == null || exchange.isBlank()) {
      exchange = "server.events";
    }
    if (routingKey == null || routingKey.isBlank()) {
      routingKey = "server.authorization.changed.v1";
    }
  }
}
