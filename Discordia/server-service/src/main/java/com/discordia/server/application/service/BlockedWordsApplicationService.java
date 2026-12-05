package com.discordia.server.application.service;

import com.discordia.server.application.command.moderation.GetBlockedWordsCommand;
import com.discordia.server.application.command.moderation.UpdateBlockedWordsCommand;
import com.discordia.server.application.port.in.moderation.GetBlockedWordsUseCase;
import com.discordia.server.application.port.in.moderation.UpdateBlockedWordsUseCase;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Frontera transaccional de las palabras prohibidas de un servidor. */
@Service
public class BlockedWordsApplicationService {

  private final GetBlockedWordsUseCase getBlockedWordsUseCase;
  private final UpdateBlockedWordsUseCase updateBlockedWordsUseCase;

  public BlockedWordsApplicationService(
      GetBlockedWordsUseCase getBlockedWordsUseCase,
      UpdateBlockedWordsUseCase updateBlockedWordsUseCase) {
    this.getBlockedWordsUseCase = getBlockedWordsUseCase;
    this.updateBlockedWordsUseCase = updateBlockedWordsUseCase;
  }

  @Transactional(readOnly = true)
  public List<ServerBlockedWord> list(UUID serverId, String requesterUsername) {
    return getBlockedWordsUseCase.execute(new GetBlockedWordsCommand(serverId), requesterUsername);
  }

  @Transactional
  public List<ServerBlockedWord> update(
      UUID serverId, List<String> words, String requesterUsername) {
    return updateBlockedWordsUseCase.execute(
        new UpdateBlockedWordsCommand(serverId, words), requesterUsername);
  }
}
