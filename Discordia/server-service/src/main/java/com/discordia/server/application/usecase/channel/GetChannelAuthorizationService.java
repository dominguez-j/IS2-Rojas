package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.command.channel.GetChannelAuthorizationCommand;
import com.discordia.server.application.port.in.channel.GetChannelAuthorizationUseCase;
import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.result.channel.ChannelAuthorization;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.ServerBlockedWord;
import com.discordia.server.domain.model.ServerMute;
import org.springframework.stereotype.Service;

/**
 * Resuelve la autorización de un usuario sobre un canal para consumidores internos (Messaging).
 * Solo lee estado: la decisión de permitir o negar la toma quien consume el resultado, comparando
 * los permisos con el permiso requerido.
 */
@Service
public class GetChannelAuthorizationService implements GetChannelAuthorizationUseCase {

  private final ChannelRepositoryPort channels;
  private final ServerPermissionVerifier permissionVerifier;
  private final ChannelPermissionResolver channelPermissions;
  private final BlockedWordRepositoryPort blockedWords;

  public GetChannelAuthorizationService(
      ChannelRepositoryPort channels,
      ServerPermissionVerifier permissionVerifier,
      ChannelPermissionResolver channelPermissions,
      BlockedWordRepositoryPort blockedWords) {
    this.channels = channels;
    this.permissionVerifier = permissionVerifier;
    this.channelPermissions = channelPermissions;
    this.blockedWords = blockedWords;
  }

  @Override
  public ChannelAuthorization execute(GetChannelAuthorizationCommand command) {
    Channel channel =
        channels
            .findById(command.channelId())
            .orElseThrow(
                () ->
                    new ChannelNotFoundException(
                        "Channel not found with id " + command.channelId()));

    EffectivePermissions permissions =
        channelPermissions.resolve(
            channel,
            permissionVerifier.permissionsOf(channel.serverId(), command.username()),
            command.username());
    // El resolver rearmó los permisos desde los roles y sus overrides de canal; el silencio
    // temporal atraviesa esos overrides, así que se vuelve a aplicar sobre el resultado.
    if (permissionVerifier.isMuted(channel.serverId(), command.username())) {
      permissions = permissions.withoutAll(ServerMute.REVOKED_PERMISSIONS);
    }

    return new ChannelAuthorization(
        channel.channelId(),
        channel.serverId(),
        channel.type(),
        permissions.granted(),
        blockedWords.findByServerId(channel.serverId()).stream()
            .map(ServerBlockedWord::word)
            .toList());
  }
}
