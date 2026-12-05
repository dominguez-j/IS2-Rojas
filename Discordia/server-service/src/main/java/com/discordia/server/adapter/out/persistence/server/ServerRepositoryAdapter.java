package com.discordia.server.adapter.out.persistence.server;

import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.model.Server;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ServerRepositoryAdapter implements ServerRepositoryPort {

  private final ServerRepository repository;
  private final ServerMapper mapper;

  public ServerRepositoryAdapter(ServerRepository repository, ServerMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public Server save(Server server) {
    ServerEntity entity = mapper.toEntity(server);
    ServerEntity saved = repository.save(entity);
    return mapper.toDomain(saved);
  }

  @Override
  public Optional<Server> findById(UUID serverId) {
    return repository.findByServerIdAndDeletedAtIsNull(serverId).map(mapper::toDomain);
  }

  @Override
  public Optional<Server> findByIdForUpdate(UUID serverId) {
    return repository.findByServerIdAndDeletedAtIsNullForUpdate(serverId).map(mapper::toDomain);
  }

  @Override
  public List<Server> findAllActive() {
    return repository.findByDeletedAtIsNull().stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<Server> findAllActiveByIdIn(List<UUID> serverIds) {
    return repository.findByServerIdInAndDeletedAtIsNull(serverIds).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
