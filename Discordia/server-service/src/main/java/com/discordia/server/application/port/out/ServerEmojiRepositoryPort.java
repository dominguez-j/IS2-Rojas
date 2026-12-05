package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ServerEmoji;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServerEmojiRepositoryPort {
  ServerEmoji save(ServerEmoji emoji);

  /** Bloquea la fila: el resultado de validación y el vencimiento no deben pisarse. */
  Optional<ServerEmoji> findByIdForUpdate(UUID emojiId);

  Optional<ServerEmoji> findAvailableByIdAndServerId(UUID emojiId, UUID serverId);

  /** Incluye los eliminados: el contenido histórico los sigue resolviendo por id. */
  List<ServerEmoji> findAllByServerId(UUID serverId);

  /** Pendientes y disponibles no eliminados: lo que ocupa la capacidad. */
  long countSlotsInUseByServerId(UUID serverId);

  boolean existsSlotByServerIdAndNameIgnoreCase(UUID serverId, String name);

  /** Pendientes cuya URL de carga venció antes de {@code limit}. */
  List<ServerEmoji> findPendingExpiringBefore(Instant limit, int batchSize);
}
