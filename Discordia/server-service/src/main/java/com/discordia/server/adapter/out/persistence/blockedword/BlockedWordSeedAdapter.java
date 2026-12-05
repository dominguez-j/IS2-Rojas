package com.discordia.server.adapter.out.persistence.blockedword;

import com.discordia.server.application.port.out.BlockedWordSeedPort;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class BlockedWordSeedAdapter implements BlockedWordSeedPort {

  private final BlockedWordSeedRepository repository;

  public BlockedWordSeedAdapter(BlockedWordSeedRepository repository) {
    this.repository = repository;
  }

  @Override
  public boolean wasApplied(UUID serverId) {
    return repository.existsById(serverId);
  }

  @Override
  public void markApplied(UUID serverId) {
    repository.save(new BlockedWordSeedEntity(serverId));
  }
}
