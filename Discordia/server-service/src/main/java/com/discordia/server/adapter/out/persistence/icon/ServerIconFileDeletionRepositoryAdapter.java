package com.discordia.server.adapter.out.persistence.icon;

import com.discordia.server.application.port.out.ServerIconFileDeletionRepositoryPort;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ServerIconFileDeletionRepositoryAdapter
    implements ServerIconFileDeletionRepositoryPort {

  private final ServerIconFileDeletionRepository repository;
  private final ServerIconFileDeletionMapper mapper;

  public ServerIconFileDeletionRepositoryAdapter(
      ServerIconFileDeletionRepository repository, ServerIconFileDeletionMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public ServerIconFileDeletion save(ServerIconFileDeletion deletion) {
    return mapper.toDomain(repository.save(mapper.toEntity(deletion)));
  }

  @Override
  public boolean existsByUploadId(UUID uploadId) {
    return repository.existsByUploadId(uploadId);
  }

  @Override
  public Optional<ServerIconFileDeletion> findByIdForUpdate(UUID deletionId) {
    return repository.findByIdForUpdate(deletionId).map(mapper::toDomain);
  }

  @Override
  public List<ServerIconFileDeletion> findUnconfirmedRequestedBefore(Instant limit, int batchSize) {
    return repository.findUnconfirmedRequestedBefore(limit, batchSize).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
