package com.discordia.server.adapter.out.persistence.blockedword;

import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class BlockedWordRepositoryAdapter implements BlockedWordRepositoryPort {

  private final BlockedWordRepository repository;
  private final BlockedWordMapper mapper;

  public BlockedWordRepositoryAdapter(BlockedWordRepository repository, BlockedWordMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public List<ServerBlockedWord> findByServerId(UUID serverId) {
    return repository.findByServerIdOrdered(serverId).stream().map(mapper::toDomain).toList();
  }

  @Override
  public void replace(UUID serverId, List<ServerBlockedWord> words) {
    repository.deleteByServerId(serverId);
    repository.saveAll(words.stream().map(mapper::toEntity).toList());
  }
}
