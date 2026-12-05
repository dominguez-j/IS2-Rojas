package com.discordia.server.application.usecase.moderation;

import com.discordia.server.application.command.moderation.UpdateBlockedWordsCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.moderation.UpdateBlockedWordsUseCase;
import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.application.port.out.BlockedWordSeedPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reemplaza la lista de palabras prohibidas de un servidor. La lista viaja normalizada (minúsculas,
 * sin bordes), deduplicada y ordenada, de modo que la API es idempotente y el resultado no depende
 * del orden de llegada.
 */
@Service
public class UpdateBlockedWordsService implements UpdateBlockedWordsUseCase {

  private final BlockedWordRepositoryPort blockedWords;
  private final BlockedWordSeedPort seeds;
  private final ServerPermissionVerifier permissionVerifier;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public UpdateBlockedWordsService(
      BlockedWordRepositoryPort blockedWords,
      BlockedWordSeedPort seeds,
      ServerPermissionVerifier permissionVerifier,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.blockedWords = blockedWords;
    this.seeds = seeds;
    this.permissionVerifier = permissionVerifier;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  @Transactional
  public List<ServerBlockedWord> execute(
      UpdateBlockedWordsCommand command, String requesterUsername) {
    var serverId = command.serverId();
    permissionVerifier.require(serverId, requesterUsername, Permission.MANAGE_MESSAGES);

    List<ServerBlockedWord> words =
        command.words().stream()
            .map(word -> ServerBlockedWord.of(serverId, word))
            // Deduplica por la palabra normalizada (el serverId es el mismo para todas).
            .distinct()
            .sorted(Comparator.comparing(ServerBlockedWord::word))
            .toList();

    blockedWords.replace(serverId, words);
    seeds.markApplied(serverId);

    // Audit log
    audit.log(
        ModerationAuditEntry.forBlockedWordsUpdate(
            serverId,
            requesterUsername,
            ModerationAction.BLOCKED_WORDS_UPDATED,
            words.size(),
            clock.instant()));

    notifier.serverChanged(serverId, AuthorizationChangeReason.BLOCKED_WORDS_UPDATED);
    return words;
  }
}
