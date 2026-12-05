package com.discordia.server.domain.model;

import java.time.Instant;
import java.util.UUID;

public record ServerMember(UUID serverId, String username, Instant joinedAt) {
  public ServerMember {
    username = new Username(username).value();
  }
}
