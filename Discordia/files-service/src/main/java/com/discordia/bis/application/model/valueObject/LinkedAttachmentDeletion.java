package com.discordia.bis.application.model.valueObject;

import java.util.Objects;
import java.util.UUID;

/** Authenticated Messaging command with immutable identity and destination. */
public record LinkedAttachmentDeletion(
    UUID deletionId,
    UUID uploadId,
    UUID messageId,
    String actorId,
    String scopeType,
    UUID scopeId) {
  public LinkedAttachmentDeletion {
    Objects.requireNonNull(deletionId);
    Objects.requireNonNull(uploadId);
    Objects.requireNonNull(messageId);
    Objects.requireNonNull(scopeId);
    if (actorId == null
        || !actorId.matches("[a-z0-9._-]{3,22}")
        || !("channel".equals(scopeType) || "dm".equals(scopeType))) {
      throw new IllegalArgumentException("Invalid attachment deletion identity");
    }
  }
}
