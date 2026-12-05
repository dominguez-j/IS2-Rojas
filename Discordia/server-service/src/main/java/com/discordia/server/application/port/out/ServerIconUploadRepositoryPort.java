package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ServerIconUpload;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServerIconUploadRepositoryPort {
  ServerIconUpload save(ServerIconUpload upload);

  /** Bloquea la fila: el resultado, la miniatura y el vencimiento no deben pisarse. */
  Optional<ServerIconUpload> findByIdForUpdate(UUID uploadId);

  Optional<ServerIconUpload> findByIdAndServerId(UUID uploadId, UUID serverId);

  /** Ícono vigente del servidor, bloqueado: dos aprobaciones simultáneas no eligen dos. */
  Optional<ServerIconUpload> findCurrentByServerIdForUpdate(UUID serverId);

  Optional<ServerIconUpload> findCurrentByServerId(UUID serverId);

  List<ServerIconUpload> findCurrentByServerIds(Collection<UUID> serverIds);

  List<ServerIconUpload> findPendingByServerIdForUpdate(UUID serverId);

  /** Todos los intentos del servidor, para pedir la baja de sus archivos al borrarlo. */
  List<ServerIconUpload> findAllByServerId(UUID serverId);

  /** Pendientes cuya URL de carga venció antes de {@code limit}. */
  List<ServerIconUpload> findPendingExpiringBefore(Instant limit, int batchSize);
}
