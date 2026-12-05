package com.discordia.server.application.usecase.moderation;

import com.discordia.server.application.command.moderation.GetBlockedWordsCommand;
import com.discordia.server.application.port.in.moderation.GetBlockedWordsUseCase;
import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.util.List;
import org.springframework.stereotype.Service;

/** Lista las palabras prohibidas de un servidor. El mismo requisito que editar la lista. */
@Service
public class GetBlockedWordsService implements GetBlockedWordsUseCase {

  private final BlockedWordRepositoryPort blockedWords;
  private final ServerPermissionVerifier permissionVerifier;

  public GetBlockedWordsService(
      BlockedWordRepositoryPort blockedWords, ServerPermissionVerifier permissionVerifier) {
    this.blockedWords = blockedWords;
    this.permissionVerifier = permissionVerifier;
  }

  @Override
  public List<ServerBlockedWord> execute(GetBlockedWordsCommand command, String requesterUsername) {
    permissionVerifier.require(command.serverId(), requesterUsername, Permission.MANAGE_MESSAGES);
    return blockedWords.findByServerId(command.serverId());
  }
}
