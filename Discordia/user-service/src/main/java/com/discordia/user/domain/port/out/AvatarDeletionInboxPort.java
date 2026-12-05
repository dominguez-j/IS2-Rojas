package com.discordia.user.domain.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AvatarDeletionInboxPort {
  Optional<UUID> findProcessedDeletion(UUID eventId);

  void recordProcessed(UUID eventId, UUID deletionId, Instant processedAt);
}
