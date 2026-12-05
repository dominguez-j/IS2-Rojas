package com.discordia.server.adapter.out.persistence.icon;

import com.discordia.server.application.port.out.ServerIconUploadRepositoryPort;
import com.discordia.server.domain.model.ServerIconStatus;
import com.discordia.server.domain.model.ServerIconUpload;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

@Component
public class ServerIconUploadRepositoryAdapter implements ServerIconUploadRepositoryPort {

  private final ServerIconUploadRepository repository;
  private final ServerIconUploadMapper mapper;

  public ServerIconUploadRepositoryAdapter(
      ServerIconUploadRepository repository, ServerIconUploadMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  /**
   * Escribe en el momento: al reemplazar el ícono, el anterior tiene que dejar de estar
   * seleccionado antes de seleccionar el nuevo, o el índice único de seleccionados lo rechaza.
   */
  @Override
  public ServerIconUpload save(ServerIconUpload upload) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(upload)));
  }

  @Override
  public Optional<ServerIconUpload> findByIdForUpdate(UUID uploadId) {
    return repository.findByIdForUpdate(uploadId).map(mapper::toDomain);
  }

  @Override
  public Optional<ServerIconUpload> findByIdAndServerId(UUID uploadId, UUID serverId) {
    return repository.findByUploadIdAndServerId(uploadId, serverId).map(mapper::toDomain);
  }

  @Override
  public Optional<ServerIconUpload> findCurrentByServerIdForUpdate(UUID serverId) {
    return repository.findSelectedForUpdate(serverId).map(mapper::toDomain);
  }

  @Override
  public Optional<ServerIconUpload> findCurrentByServerId(UUID serverId) {
    return repository.findByServerIdAndSelectedTrue(serverId).map(mapper::toDomain);
  }

  @Override
  public List<ServerIconUpload> findCurrentByServerIds(Collection<UUID> serverIds) {
    return repository.findByServerIdInAndSelectedTrue(serverIds).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<ServerIconUpload> findPendingByServerIdForUpdate(UUID serverId) {
    return repository.findByServerIdAndStatusForUpdate(serverId, ServerIconStatus.PENDING).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<ServerIconUpload> findAllByServerId(UUID serverId) {
    return repository.findByServerIdOrderByCreatedAtAsc(serverId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<ServerIconUpload> findPendingExpiringBefore(Instant limit, int batchSize) {
    return repository
        .findByStatusAndUploadExpiresAtBeforeOrderByUploadExpiresAtAsc(
            ServerIconStatus.PENDING, limit, PageRequest.of(0, batchSize))
        .stream()
        .map(mapper::toDomain)
        .toList();
  }
}
