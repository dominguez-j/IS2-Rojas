package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.command.channel.ListVisibleChannelsCommand;
import com.discordia.server.application.port.in.channel.ListVisibleChannelsUseCase;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.channel.VisibleChannel;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMember;
import com.discordia.server.domain.model.Username;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Canales de texto que un usuario ve en todos sus servidores, para que Messaging calcule los no
 * leídos sin autorizar canal por canal. Usa el mismo cálculo que {@link
 * GetChannelAuthorizationService}, así un canal listado acá también pasa la autorización.
 */
@Service
public class ListVisibleChannelsService implements ListVisibleChannelsUseCase {

  private final ServerMemberRepositoryPort members;
  private final ServerRepositoryPort servers;
  private final ChannelRepositoryPort channels;
  private final ServerPermissionVerifier permissionVerifier;
  private final ChannelPermissionResolver channelPermissions;

  public ListVisibleChannelsService(
      ServerMemberRepositoryPort members,
      ServerRepositoryPort servers,
      ChannelRepositoryPort channels,
      ServerPermissionVerifier permissionVerifier,
      ChannelPermissionResolver channelPermissions) {
    this.members = members;
    this.servers = servers;
    this.channels = channels;
    this.permissionVerifier = permissionVerifier;
    this.channelPermissions = channelPermissions;
  }

  @Override
  public List<VisibleChannel> execute(ListVisibleChannelsCommand command) {
    String username = new Username(command.username()).value();
    List<UUID> serverIds =
        members.findByUsername(username).stream().map(ServerMember::serverId).toList();

    if (serverIds.isEmpty()) {
      return List.of();
    }

    List<VisibleChannel> visible = new ArrayList<>();
    for (Server server : servers.findAllActiveByIdIn(serverIds)) {
      EffectivePermissions serverPermissions = permissionVerifier.permissionsOf(server, username);
      for (Channel channel : channels.findByServerId(server.serverId())) {
        if (channel.type() == ChannelType.TEXT
            && channelPermissions
                .resolve(channel, serverPermissions, username)
                .grants(Permission.VIEW_CHANNELS)) {
          visible.add(new VisibleChannel(channel.channelId(), server.serverId()));
        }
      }
    }
    return visible;
  }
}
