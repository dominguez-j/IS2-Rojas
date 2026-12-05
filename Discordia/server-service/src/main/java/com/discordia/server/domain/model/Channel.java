package com.discordia.server.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Channel(
    UUID channelId,
    UUID serverId,
    UUID categoryId,
    int position,
    String name,
    String topic,
    ChannelType type,
    Instant createdAt,
    String createdBy,
    Instant updatedAt,
    String updatedBy,
    Instant deletedAt,
    String deletedBy) {
  public enum ChannelType {
    TEXT,
    VOICE
  }
}
