package com.discordia.user.domain.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AvatarValidationInboxPort {
  Optional<UUID> findProcessedUpload(UUID eventId);

  /** Inserts a receipt in the same transaction as the result; never overwrites an existing ID. */
  void recordProcessed(UUID eventId, UUID uploadId, Instant processedAt);
}
