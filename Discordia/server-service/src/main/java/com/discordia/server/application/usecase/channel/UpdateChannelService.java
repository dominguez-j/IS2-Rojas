package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.command.channel.UpdateChannelCommand;
import com.discordia.server.application.port.in.channel.UpdateChannelUseCase;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.ChannelOrderingService;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class UpdateChannelService implements UpdateChannelUseCase {

  private final ChannelRepositoryPort channelRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ChannelOrderingService channelOrderingService;
  private final ServerPermissionVerifier permissionVerifier;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public UpdateChannelService(
      ChannelRepositoryPort channelRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ChannelOrderingService channelOrderingService,
      ServerPermissionVerifier permissionVerifier,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.channelRepositoryPort = channelRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.channelOrderingService = channelOrderingService;
    this.permissionVerifier = permissionVerifier;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public Channel execute(UpdateChannelCommand command, String requesterUsername) {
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
        permissionVerifier.require(server, requesterUsername, Permission.MANAGE_CHANNELS);
    EffectivePermissions serverPermissions =
        permissionVerifier.permissionsOf(server, actorUsername);

    Channel updated =
        new Channel(
            channel.channelId(),
            channel.serverId(),
            channel.categoryId(),
            channel.position(),
            command.name() != null ? command.name() : channel.name(),
            command.topic() != null ? command.topic() : channel.topic(),
            channel.type(),
            channel.createdAt(),
            channel.createdBy(),
            Instant.now(),
            actorUsername,
            channel.deletedAt(),
            channel.deletedBy());

    Channel saved;
    if (command.position() == null) {
      saved = channelRepositoryPort.save(updated);
    } else {
      saved = reorder(updated, command.position(), serverPermissions, actorUsername);
    }

    // Audit log: actualización de canal (nombre, tema o posición).
    audit.log(
        ModerationAuditEntry.forChannelAction(
            saved.serverId(),
            actorUsername,
            ModerationAction.CHANNEL_UPDATED,
            saved.channelId(),
            saved.name(),
            clock.instant()));

    return saved;
  }

  private Channel reorder(
      Channel target,
      int requestedPosition,
      EffectivePermissions serverPermissions,
      String actorUsername) {
    List<Channel> siblings =
        new ArrayList<>(
            target.categoryId() == null
                ? channelRepositoryPort.findByServerIdAndCategoryIdIsNull(target.serverId())
                : channelRepositoryPort.findByServerIdAndCategoryId(
                    target.serverId(), target.categoryId()));
    siblings.removeIf(channel -> channel.channelId().equals(target.channelId()));
    int index =
        channelOrderingService.insertionIndexForVisibleRank(
            serverPermissions, actorUsername, siblings, requestedPosition);
    siblings.add(index, target);

    Channel result = target;
    for (int i = 0; i < siblings.size(); i++) {
      Channel saved = channelRepositoryPort.save(withPosition(siblings.get(i), i, actorUsername));
      if (saved.channelId().equals(target.channelId())) {
        result = saved;
      }
    }
    return result;
  }

  private Channel withPosition(Channel channel, int position, String actorUsername) {
    return new Channel(
        channel.channelId(),
        channel.serverId(),
        channel.categoryId(),
        position,
        channel.name(),
        channel.topic(),
        channel.type(),
        channel.createdAt(),
        channel.createdBy(),
        Instant.now(),
        actorUsername,
        channel.deletedAt(),
        channel.deletedBy());
  }
}
