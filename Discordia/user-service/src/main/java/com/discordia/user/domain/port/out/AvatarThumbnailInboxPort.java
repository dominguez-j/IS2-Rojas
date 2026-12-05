package com.discordia.user.domain.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AvatarThumbnailInboxPort {
  Optional<UUID> findProcessedUpload(UUID eventId);

  /**
   * Inserta un recibo en la misma transacción que el resultado; nunca sobrescribe uno existente.
   */
  void recordProcessed(UUID eventId, UUID uploadId, Instant processedAt);
}
