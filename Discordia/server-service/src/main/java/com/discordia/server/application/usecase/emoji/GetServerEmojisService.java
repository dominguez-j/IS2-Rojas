package com.discordia.server.application.usecase.emoji;

import com.discordia.server.application.command.emoji.GetServerEmojisCommand;
import com.discordia.server.application.port.in.emoji.GetServerEmojisUseCase;
import com.discordia.server.application.port.out.EmojiImageStoragePort;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.emoji.ServerEmojiCatalog;
import com.discordia.server.application.result.emoji.ServerEmojiView;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.EmojiStatus;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerEmoji;
import com.discordia.server.domain.model.Username;
import java.util.List;
import org.springframework.stereotype.Service;

/** Lista los emojis del servidor para cualquiera de sus miembros. */
@Service
public class GetServerEmojisService implements GetServerEmojisUseCase {

  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final ServerEmojiRepositoryPort emojis;
  private final ServerPermissionVerifier permissionVerifier;
  private final ServerEmojiCapacity capacity;
  private final EmojiImageStoragePort storage;

  public GetServerEmojisService(
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      ServerEmojiRepositoryPort emojis,
      ServerPermissionVerifier permissionVerifier,
      ServerEmojiCapacity capacity,
      EmojiImageStoragePort storage) {
    this.servers = servers;
    this.members = members;
    this.emojis = emojis;
    this.permissionVerifier = permissionVerifier;
    this.capacity = capacity;
    this.storage = storage;
  }

  @Override
  public ServerEmojiCatalog execute(GetServerEmojisCommand command) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String viewer = new Username(command.requesterUsername()).value();
    if (!server.ownerUsername().equals(viewer)
        && !members.existsByServerIdAndUsername(server.serverId(), viewer)) {
      throw new ServerAccessDeniedException(
          "Only members of server " + server.serverId() + " can list its emojis");
    }

    List<ServerEmoji> all = emojis.findAllByServerId(server.serverId());
    long used = all.stream().filter(ServerEmoji::occupiesSlot).count();
    boolean canManage =
        permissionVerifier.permissionsOf(server, viewer).grants(Permission.MANAGE_EMOJIS);

    // Los que tienen imagen los ve cualquiera (los eliminados, para el historial); pendientes y
    // rechazados solo quien gestiona, para seguir su carga. Los vencidos no se muestran.
    List<ServerEmojiView> visible =
        all.stream()
            .filter(
                emoji -> emoji.hasImage() || (canManage && emoji.status() != EmojiStatus.EXPIRED))
            .map(
                emoji ->
                    new ServerEmojiView(
                        emoji, emoji.hasImage() ? storage.readUrl(emoji.imageObject()) : null))
            .toList();

    return new ServerEmojiCatalog(visible, used, capacity.of(server.serverId()), canManage);
  }
}
