package com.discordia.server.adapter.out.persistence.ban;

import com.discordia.server.application.port.out.ServerBanRepositoryPort;
import com.discordia.server.domain.model.ServerBan;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ServerBanRepositoryAdapter implements ServerBanRepositoryPort {

  private final ServerBanRepository repository;
  private final ServerBanMapper mapper;

  public ServerBanRepositoryAdapter(ServerBanRepository repository, ServerBanMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public ServerBan save(ServerBan ban) {
    return mapper.toDomain(repository.save(mapper.toEntity(ban)));
  }

  @Override
  public boolean existsByServerIdAndUsername(UUID serverId, String username) {
    return repository.existsByIdServerIdAndIdUsername(serverId, username);
  }

  @Override
  public List<ServerBan> findByServerId(UUID serverId) {
    return repository.findByIdServerIdOrderByBannedAtDesc(serverId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public void delete(UUID serverId, String username) {
    repository.deleteById(new ServerBanId(serverId, username));
  }
}
