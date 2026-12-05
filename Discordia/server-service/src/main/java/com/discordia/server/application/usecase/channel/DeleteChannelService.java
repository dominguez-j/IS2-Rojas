package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.command.channel.DeleteChannelCommand;
import com.discordia.server.application.port.in.channel.DeleteChannelUseCase;
import com.discordia.server.application.port.out.ChannelDeletionEventPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import org.springframework.stereotype.Service;

@Service
public class DeleteChannelService implements DeleteChannelUseCase {

  private final ChannelRepositoryPort channelRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final ChannelDeletionEventPort channelDeletionEventPort;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public DeleteChannelService(
      ChannelRepositoryPort channelRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      ChannelDeletionEventPort channelDeletionEventPort,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.channelRepositoryPort = channelRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.channelDeletionEventPort = channelDeletionEventPort;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public void execute(DeleteChannelCommand command) {
    Channel channel =
        channelRepositoryPort
            .findById(command.channelId())
            .orElseThrow(() -> new ChannelNotFoundException("Channel not found"));

    Server server =
        serverRepositoryPort
            .findById(channel.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + channel.serverId()));

    String actorUsername =
        permissionVerifier.require(server, command.requesterUsername(), Permission.MANAGE_CHANNELS);

    channelRepositoryPort.deleteById(command.channelId());
    channelDeletionEventPort.channelDeleted(channel.channelId(), channel.serverId(), actorUsername);

    // Audit log
    audit.log(
        ModerationAuditEntry.forChannelAction(
            channel.serverId(),
            actorUsername,
            ModerationAction.CHANNEL_DELETED,
            channel.channelId(),
            channel.name(),
            clock.instant()));
  }
}
