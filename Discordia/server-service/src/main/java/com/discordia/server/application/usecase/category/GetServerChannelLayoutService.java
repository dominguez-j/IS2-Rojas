package com.discordia.server.application.usecase.category;

import com.discordia.server.application.command.category.GetServerChannelLayoutCommand;
import com.discordia.server.application.port.in.category.GetServerChannelLayoutUseCase;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.category.ChannelWithPermissions;
import com.discordia.server.application.result.category.ServerChannelLayout;
import com.discordia.server.application.result.category.ServerChannelLayout.CategoryGroup;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMute;
import com.discordia.server.domain.model.Username;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Agrupa los canales del servidor por categoría para el sidebar, dejando fuera los que el usuario
 * no puede ver: aplica el mismo cálculo de permisos que {@link
 * com.discordia.server.application.usecase.channel.GetChannelsByServerService} y {@link
 * com.discordia.server.application.usecase.channel.ListVisibleChannelsService}. Cada canal además
 * viaja con los permisos efectivos del viewer, para que la UI bloquee el composer sin consultar
 * canal por canal. Las categorías no se filtran aunque queden sin canales: son el destino de
 * arrastre y no tienen permisos propios.
 */
@Service
public class GetServerChannelLayoutService implements GetServerChannelLayoutUseCase {

  private static final Comparator<Channel> BY_POSITION_THEN_NAME =
      Comparator.comparingInt(Channel::position)
          .thenComparing(channel -> channel.name().toLowerCase());

  private final CategoryRepositoryPort categoryRepositoryPort;
  private final ChannelRepositoryPort channelRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final ChannelPermissionResolver channelPermissions;

  public GetServerChannelLayoutService(
      CategoryRepositoryPort categoryRepositoryPort,
      ChannelRepositoryPort channelRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      ChannelPermissionResolver channelPermissions) {
    this.categoryRepositoryPort = categoryRepositoryPort;
    this.channelRepositoryPort = channelRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.channelPermissions = channelPermissions;
  }

  @Override
  public ServerChannelLayout execute(GetServerChannelLayoutCommand command) {
    UUID serverId = command.serverId();

    // Sin servidor el layout sale vacío, como antes: este endpoint solo documenta 200 y 422, y
    // cambiarlo a 404 no es parte de la tarea de visibilidad.
    Server server = serverRepositoryPort.findById(serverId).orElse(null);
    if (server == null) {
      return new ServerChannelLayout(List.of(), List.of());
    }

    // Los permisos del viewer sobre el servidor y el silencio se resuelven una vez por pedido;
    // el efecto por canal sale de re-aplicarlos sobre cada canal.
    String username = new Username(command.username()).value();
    EffectivePermissions serverPermissions = permissionVerifier.permissionsOf(server, username);
    boolean muted = permissionVerifier.isMuted(serverId, username);

    Map<UUID, EffectivePermissions> permissionsByChannel = new HashMap<>();
    List<Channel> visible = new ArrayList<>();
    for (Channel channel :
        channelRepositoryPort.findByServerId(serverId).stream()
            .sorted(BY_POSITION_THEN_NAME)
            .toList()) {
      EffectivePermissions permissions = permissionsOn(channel, serverPermissions, username, muted);
      permissionsByChannel.put(channel.channelId(), permissions);
      if (permissions.grants(Permission.VIEW_CHANNELS)) {
        visible.add(channel);
      }
    }

    Map<UUID, List<Channel>> channelsByCategory =
        visible.stream()
            .filter(channel -> channel.categoryId() != null)
            .collect(Collectors.groupingBy(Channel::categoryId));

    List<CategoryGroup> groups =
        categoryRepositoryPort.findByServerId(serverId).stream()
            .map(
                category ->
                    new CategoryGroup(
                        category,
                        withPermissions(
                            channelsByCategory.getOrDefault(category.categoryId(), List.of()),
                            permissionsByChannel)))
            .toList();

    List<ChannelWithPermissions> uncategorized =
        withPermissions(
            visible.stream().filter(channel -> channel.categoryId() == null).toList(),
            permissionsByChannel);

    return new ServerChannelLayout(groups, uncategorized);
  }

  /**
   * Permisos finales del viewer sobre un canal: el resolver rearma desde los roles y sus overrides,
   * y el silencio vigente atraviesa esos overrides, así que se re-aplica sobre el resultado.
   */
  private EffectivePermissions permissionsOn(
      Channel channel, EffectivePermissions serverPermissions, String username, boolean muted) {
    EffectivePermissions permissions =
        channelPermissions.resolve(channel, serverPermissions, username);
    if (!muted) {
      return permissions;
    }
    return permissions.withoutAll(ServerMute.REVOKED_PERMISSIONS);
  }

  private List<ChannelWithPermissions> withPermissions(
      List<Channel> channels, Map<UUID, EffectivePermissions> permissionsByChannel) {
    return channels.stream()
        .map(
            channel ->
                new ChannelWithPermissions(channel, permissionsByChannel.get(channel.channelId())))
        .toList();
  }
}
