package com.discordia.server.application.usecase.server;

import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.application.port.out.BlockedWordSeedPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.util.UUID;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Materializa una sola vez el diccionario en servidores creados antes de esta funcionalidad. */
@Service
public class BlockedWordsSeedService {

  private final ServerRepositoryPort servers;
  private final BlockedWordRepositoryPort blockedWords;
  private final BlockedWordSeedPort seeds;

  public BlockedWordsSeedService(
      ServerRepositoryPort servers,
      BlockedWordRepositoryPort blockedWords,
      BlockedWordSeedPort seeds) {
    this.servers = servers;
    this.blockedWords = blockedWords;
    this.seeds = seeds;
  }

  @EventListener(ApplicationReadyEvent.class)
  @Transactional
  public void seedExistingServers() {
    for (var server : servers.findAllActive()) {
      UUID serverId = server.serverId();
      if (!seeds.wasApplied(serverId)) {
        blockedWords.replace(
            serverId,
            LibraryBlockedWords.WORDS.stream()
                .map(word -> new ServerBlockedWord(serverId, word))
                .toList());
        seeds.markApplied(serverId);
      }
    }
  }
}
