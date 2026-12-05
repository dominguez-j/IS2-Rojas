package com.discordia.bis.application.model.valueObject;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** A channel in a server or a direct conversation identified by its scope ID. */
public record MessageUploadDestination(Optional<UUID> serverId, UUID scopeId) {
  public MessageUploadDestination {
    Objects.requireNonNull(serverId);
    Objects.requireNonNull(scopeId);
  }

  public String objectKey(UUID uploadId) {
    return serverId
        .map(id -> "server-files/" + id + "/" + uploadId)
        .orElseGet(() -> "dm-files/" + uploadId);
  }
}
