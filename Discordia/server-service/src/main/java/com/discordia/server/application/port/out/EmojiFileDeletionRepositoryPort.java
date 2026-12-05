package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.EmojiFileDeletion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmojiFileDeletionRepositoryPort {
  EmojiFileDeletion save(EmojiFileDeletion deletion);

  boolean existsByEmojiId(UUID emojiId);

  /** Bloquea la fila: una confirmación y un reintento simultáneos no deben pisarse. */
  Optional<EmojiFileDeletion> findByIdForUpdate(UUID deletionId);

  /**
   * Sin confirmar, pedidas antes de {@code limit} y ya ejecutables antes de {@code limit}: el
   * servicio de imágenes no la empieza antes de {@code notBefore}, así que la espera se cuenta
   * desde la más tardía de las dos fechas.
   */
  List<EmojiFileDeletion> findUnconfirmedRequestedBefore(Instant limit, int batchSize);
}
