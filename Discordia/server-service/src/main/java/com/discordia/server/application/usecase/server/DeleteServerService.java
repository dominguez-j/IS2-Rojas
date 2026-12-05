package com.discordia.server.application.usecase.server;

import com.discordia.server.application.command.server.DeleteServerCommand;
import com.discordia.server.application.port.in.server.DeleteServerUseCase;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelDeletionEventPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.PushPermissionChanges;
import com.discordia.server.application.port.out.ServerDeletionJobPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
public class DeleteServerService implements DeleteServerUseCase {

  private final ServerRepositoryPort serverRepositoryPort;
  private final ObjectProvider<PushPermissionChanges> pushPermissionChanges;
  private final CategoryRepositoryPort categoryRepositoryPort;
  private final ChannelRepositoryPort channelRepositoryPort;
  private final ChannelDeletionEventPort channelDeletionEventPort;
  private final ServerDeletionJobPort serverDeletionJobPort;
  private final ServerMemberRepositoryPort members;

  public DeleteServerService(
      ServerRepositoryPort serverRepositoryPort,
      CategoryRepositoryPort categoryRepositoryPort,
      ChannelRepositoryPort channelRepositoryPort,
      ChannelDeletionEventPort channelDeletionEventPort,
      ServerDeletionJobPort serverDeletionJobPort,
      ServerMemberRepositoryPort members,
      ObjectProvider<PushPermissionChanges> pushPermissionChanges) {
    this.serverRepositoryPort = serverRepositoryPort;
    this.categoryRepositoryPort = categoryRepositoryPort;
    this.channelRepositoryPort = channelRepositoryPort;
    this.channelDeletionEventPort = channelDeletionEventPort;
    this.serverDeletionJobPort = serverDeletionJobPort;
    this.members = members;
    this.pushPermissionChanges = pushPermissionChanges;
  }

  @Override
  public void execute(DeleteServerCommand command) {
    deleteServer(command.serverId(), command.deletedBy(), true);
  }

  /** El backoffice usa el mismo ciclo de vida, sin exigir que el actor sea el propietario. */
  public void deleteAsStaff(UUID serverId, String deletedBy) {
    deleteServer(serverId, deletedBy, false);
  }

  private void deleteServer(UUID serverId, String deletedBy, boolean requireOwner) {
    Server server =
        serverRepositoryPort
            .findById(serverId)
            .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));

    if (requireOwner && !server.ownerUsername().equals(deletedBy)) {
      throw new ServerAccessDeniedException("Only the server owner can delete this server");
    }

    Instant now = Instant.now();
    Server deleted =
        new Server(
            server.serverId(),
            server.name(),
            server.description(),
            server.ownerUsername(),
            server.defaultRoleId(),
            server.createdAt(),
            server.createdBy(),
            now,
            deletedBy,
            now,
            deletedBy);

    pushPermissionChanges.ifAvailable(
        changes ->
            changes.record(
                UUID.randomUUID(),
                server.serverId(),
                List.of(),
                members.findByServerId(server.serverId()).stream()
                    .map(ServerMember::username)
                    .toList(),
                "server_deleted",
                now));
    serverRepositoryPort.save(deleted);
    List<Channel> channels = channelRepositoryPort.findByServerId(server.serverId());
    categoryRepositoryPort.softDeleteByServerId(server.serverId(), deletedBy);
    channelRepositoryPort.softDeleteByServerId(server.serverId(), deletedBy);
    channels.forEach(
        channel ->
            channelDeletionEventPort.channelDeleted(
                channel.channelId(), server.serverId(), deletedBy));
    serverDeletionJobPort.enqueue(server.serverId(), deletedBy, now);
  }
}
