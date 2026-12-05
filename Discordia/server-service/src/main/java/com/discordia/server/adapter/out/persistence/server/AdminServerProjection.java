package com.discordia.server.adapter.out.persistence.server;

import java.time.Instant;
import java.util.UUID;

public interface AdminServerProjection {
  UUID getServerId();

  String getName();

  String getOwnerUsername();

  long getMemberCount();

  Instant getCreatedAt();
}
