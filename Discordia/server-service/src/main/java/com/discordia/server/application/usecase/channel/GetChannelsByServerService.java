package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.command.channel.GetChannelsByServerCommand;
import com.discordia.server.application.port.in.channel.GetChannelsByServerUseCase;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.Username;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Canales del servidor que el usuario puede ver: además de pertenecer al servidor, cada canal tiene
 * que pasar el mismo cálculo de permisos que usan la autorización de canal y el listado interno de
 * Messaging, así un canal oculto no se filtra recién en un consumidor.
 */
@Service
public class GetChannelsByServerService implements GetChannelsByServerUseCase {

  private final ChannelRepositoryPort channelRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final ChannelPermissionResolver channelPermissions;

  public GetChannelsByServerService(
      ChannelRepositoryPort channelRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      ChannelPermissionResolver channelPermissions) {
    this.channelRepositoryPort = channelRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.channelPermissions = channelPermissions;
  }

  @Override
  public List<Channel> execute(GetChannelsByServerCommand command) {
    // Sin servidor no hay nada que listar: se mantiene la respuesta vacía de antes en lugar de
    // 404, porque el contrato de este endpoint solo documenta 200 y 422.
    return serverRepositoryPort
        .findById(command.serverId())
        .map(server -> visibleChannels(server, command.username()))
        .orElse(List.of());
  }

  private List<Channel> visibleChannels(Server server, String requestedBy) {
    String username = new Username(requestedBy).value();
    EffectivePermissions serverPermissions = permissionVerifier.permissionsOf(server, username);

    return channelRepositoryPort.findByServerId(server.serverId()).stream()
        .filter(
            channel ->
                channelPermissions
                    .resolve(channel, serverPermissions, username)
                    .grants(Permission.VIEW_CHANNELS))
        .toList();
  }
}
