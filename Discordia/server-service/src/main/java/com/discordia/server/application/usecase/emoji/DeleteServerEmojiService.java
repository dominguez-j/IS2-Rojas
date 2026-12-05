package com.discordia.server.application.usecase.emoji;

import com.discordia.server.application.command.emoji.DeleteServerEmojiCommand;
import com.discordia.server.application.port.in.emoji.DeleteServerEmojiUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.emoji.EmojiNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ServerEmoji;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Da de baja un emoji disponible. La imagen no se borra del bucket: los mensajes y reacciones que
 * ya lo usaban la siguen mostrando.
 */
@Service
public class DeleteServerEmojiService implements DeleteServerEmojiUseCase {

  private final ServerEmojiRepositoryPort emojis;
  private final ServerPermissionVerifier permissionVerifier;
  private final Clock clock;
  private final ModerationAuditLoggerPort audit;

  public DeleteServerEmojiService(
      ServerEmojiRepositoryPort emojis,
      ServerPermissionVerifier permissionVerifier,
      Clock clock,
      ModerationAuditLoggerPort audit) {
    this.emojis = emojis;
    this.permissionVerifier = permissionVerifier;
    this.clock = clock;
    this.audit = audit;
  }

  @Override
  public void execute(DeleteServerEmojiCommand command) {
    String actor =
        permissionVerifier.require(
            command.serverId(), command.requesterUsername(), Permission.MANAGE_EMOJIS);

    ServerEmoji emoji =
        emojis
            .findAvailableByIdAndServerId(command.emojiId(), command.serverId())
            .orElseThrow(
                () -> new EmojiNotFoundException("Emoji not found with id " + command.emojiId()));

    ServerEmoji deleted = emojis.save(emoji.delete(actor, clock.instant()));

    // Audit log: eliminación de emoji.
    audit.log(
        ModerationAuditEntry.forEmojiAction(
            deleted.serverId(),
            actor,
            ModerationAction.EMOJI_DELETED,
            deleted.name(),
            deleted.deletedAt()));
  }
}
