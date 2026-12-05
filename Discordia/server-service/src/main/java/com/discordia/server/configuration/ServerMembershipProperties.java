package com.discordia.server.configuration;

import com.discordia.server.adapter.messaging.contract.ServerMembershipContract;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "server-membership")
public record ServerMembershipProperties(String requestsExchange, String queue) {
  public ServerMembershipProperties {
    if (requestsExchange == null || requestsExchange.isBlank())
      requestsExchange = ServerMembershipContract.REQUEST_EXCHANGE;
    if (queue == null || queue.isBlank()) queue = ServerMembershipContract.REQUEST_QUEUE;
  }
}
