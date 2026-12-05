package com.discordia.server.application.usecase.emoji;

import com.discordia.server.application.command.emoji.RequestEmojiUploadCommand;
import com.discordia.server.application.port.in.emoji.RequestEmojiUploadUseCase;
import com.discordia.server.application.port.out.EmojiImageStoragePort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.emoji.EmojiUploadTicket;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.emoji.EmojiCapacityExceededException;
import com.discordia.server.domain.exception.emoji.EmojiNameAlreadyExistsException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.EmojiUpload;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerEmoji;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Reserva un emoji pendiente y firma la carga de su archivo. Permiso, nombre, tipo, tamaño y
 * capacidad se validan antes de entregar la URL, así un rechazo nunca llega a subir nada.
 *
 * <p>El pendiente ya ocupa un lugar y la fila del servidor se bloquea, para que dos cargas
 * concurrentes no superen juntas la capacidad: la segunda espera y cuenta con la primera.
 */
@Service
public class RequestEmojiUploadService implements RequestEmojiUploadUseCase {

  private final ServerRepositoryPort servers;
  private final ServerEmojiRepositoryPort emojis;
  private final EmojiImageStoragePort storage;
  private final ServerPermissionVerifier permissionVerifier;
  private final ServerEmojiCapacity capacity;
  private final Clock clock;
  private final ModerationAuditLoggerPort audit;

  public RequestEmojiUploadService(
      ServerRepositoryPort servers,
      ServerEmojiRepositoryPort emojis,
      EmojiImageStoragePort storage,
      ServerPermissionVerifier permissionVerifier,
      ServerEmojiCapacity capacity,
      Clock clock,
      ModerationAuditLoggerPort audit) {
    this.servers = servers;
    this.emojis = emojis;
    this.storage = storage;
    this.permissionVerifier = permissionVerifier;
    this.capacity = capacity;
    this.clock = clock;
    this.audit = audit;
  }

  @Override
  public EmojiUploadTicket execute(RequestEmojiUploadCommand command) {
    Server server =
        servers
            .findByIdForUpdate(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actor =
        permissionVerifier.require(server, command.requesterUsername(), Permission.MANAGE_EMOJIS);

    String name = ServerEmoji.validName(command.name());
    EmojiUpload upload = new EmojiUpload(command.contentType(), command.sizeBytes());

    if (emojis.existsSlotByServerIdAndNameIgnoreCase(server.serverId(), name)) {
      throw new EmojiNameAlreadyExistsException(
          "An emoji named '" + name + "' already exists in this server");
    }

    int limit = capacity.of(server.serverId());
    if (emojis.countSlotsInUseByServerId(server.serverId()) >= limit) {
      throw new EmojiCapacityExceededException(
          "The server has no free emoji slots (limit " + limit + ")");
    }

    UUID emojiId = UUID.randomUUID();
    var signed = storage.uploadUrl(emojiId, upload);
    var emoji =
        emojis.save(
            ServerEmoji.pending(
                emojiId,
                server.serverId(),
                name,
                upload,
                actor,
                clock.instant(),
                signed.expiresAt()));

    // Audit log: subida de emoji.
    audit.log(
        ModerationAuditEntry.forEmojiAction(
            emoji.serverId(),
            actor,
            ModerationAction.EMOJI_UPLOADED,
            emoji.name(),
            emoji.createdAt()));

    return new EmojiUploadTicket(emoji, signed);
  }
}
