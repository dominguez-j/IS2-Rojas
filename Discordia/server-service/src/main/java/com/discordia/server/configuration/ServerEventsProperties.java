package com.discordia.server.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "server-events")
public record ServerEventsProperties(String exchange, String routingKey) {

  public ServerEventsProperties {
    if (exchange == null || exchange.isBlank()) {
      exchange = "server.events";
    }
    if (routingKey == null || routingKey.isBlank()) {
      routingKey = "channel.deleted.v1";
    }
  }
}
