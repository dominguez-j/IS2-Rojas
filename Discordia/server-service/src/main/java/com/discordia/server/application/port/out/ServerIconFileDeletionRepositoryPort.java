package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ServerIconFileDeletion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServerIconFileDeletionRepositoryPort {
  ServerIconFileDeletion save(ServerIconFileDeletion deletion);

  boolean existsByUploadId(UUID uploadId);

  /** Bloquea la fila: una confirmación y un reintento simultáneos no deben pisarse. */
  Optional<ServerIconFileDeletion> findByIdForUpdate(UUID deletionId);

  /** Sin confirmar y pedidas antes de {@code limit}, salteando las que otro nodo tiene tomadas. */
  List<ServerIconFileDeletion> findUnconfirmedRequestedBefore(Instant limit, int batchSize);
}
