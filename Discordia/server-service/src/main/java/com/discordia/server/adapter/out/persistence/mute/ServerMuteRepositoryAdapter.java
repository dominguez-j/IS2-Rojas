package com.discordia.server.adapter.out.persistence.mute;

import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.domain.model.ServerMute;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ServerMuteRepositoryAdapter implements ServerMuteRepositoryPort {

  private final ServerMuteRepository repository;
  private final ServerMuteMapper mapper;

  public ServerMuteRepositoryAdapter(ServerMuteRepository repository, ServerMuteMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public ServerMute save(ServerMute mute) {
    return mapper.toDomain(repository.save(mapper.toEntity(mute)));
  }

  @Override
  public boolean existsByServerIdAndUsername(UUID serverId, String username) {
    return repository.existsByIdServerIdAndIdUsername(serverId, username);
  }

  @Override
  public Optional<ServerMute> findActive(UUID serverId, String username, Instant now) {
    return repository
        .findById(new ServerMuteId(serverId, username))
        .map(mapper::toDomain)
        .filter(mute -> mute.isActiveAt(now));
  }

  @Override
  public List<ServerMute> findActiveByServerId(UUID serverId, Instant now) {
    return repository.findActiveByServerId(serverId, now).stream().map(mapper::toDomain).toList();
  }

  @Override
  public void delete(UUID serverId, String username) {
    repository.deleteById(new ServerMuteId(serverId, username));
  }
}
