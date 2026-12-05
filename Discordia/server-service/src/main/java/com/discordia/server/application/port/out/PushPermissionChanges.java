package com.discordia.server.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Captures an authorization mutation for the asynchronous exchange with Notifications Service. */
public interface PushPermissionChanges {
  /** Records the revisions and delivery obligation in the caller's transaction. */
  void record(
      UUID eventId,
      UUID serverId,
      List<UUID> channelIds,
      List<String> usernames,
      String reason,
      Instant occurredAt);
}
