package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.command.channel.OverrideChannelRolePermissionsCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.channel.OverrideChannelRolePermissionsUseCase;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.channel.ChannelRolePermissionsOverride;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.MemberHierarchyChecker;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

@Service
public class OverrideChannelRolePermissionsService
    implements OverrideChannelRolePermissionsUseCase {

  private final ChannelRepositoryPort channelRepositoryPort;
  private final RoleRepositoryPort roleRepositoryPort;
  private final ChannelRolePermissionRepositoryPort channelRolePermissionRepositoryPort;
  private final RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final MemberHierarchyChecker hierarchyChecker;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public OverrideChannelRolePermissionsService(
      ChannelRepositoryPort channelRepositoryPort,
      RoleRepositoryPort roleRepositoryPort,
      ChannelRolePermissionRepositoryPort channelRolePermissionRepositoryPort,
      RolePermissionRepositoryPort rolePermissionRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      MemberHierarchyChecker hierarchyChecker,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.channelRepositoryPort = channelRepositoryPort;
    this.roleRepositoryPort = roleRepositoryPort;
    this.channelRolePermissionRepositoryPort = channelRolePermissionRepositoryPort;
    this.rolePermissionRepositoryPort = rolePermissionRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.hierarchyChecker = hierarchyChecker;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  public ChannelRolePermissionsOverride execute(
      OverrideChannelRolePermissionsCommand command, String requesterUsername) {
    Channel channel =
        channelRepositoryPort
            .findById(command.channelId())
            .filter(existing -> existing.deletedAt() == null)
            .orElseThrow(
                () ->
                    new ChannelNotFoundException(
                        "Channel not found with id " + command.channelId()));

    Role role =
        roleRepositoryPort
            .findById(command.roleId())
            .filter(existing -> existing.deletedAt() == null)
            .orElseThrow(
                () -> new RoleNotFoundException("Role not found with id " + command.roleId()));

    // Verificar que el rol pertenece al mismo servidor que el canal
    if (!role.serverId().equals(channel.serverId())) {
      throw new RoleNotFoundException("Role not found with id " + command.roleId());
    }

    Server server =
        serverRepositoryPort
            .findById(channel.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + channel.serverId()));

    String actorUsername =
        permissionVerifier.require(server, requesterUsername, Permission.MANAGE_ROLES);

    // El catálogo del canal acepta `administrator`, así que sin este chequeo esta puerta de
    // entrada esquivaría el control que sí aplica la ruta de roles del servidor: con solo
    // manage_roles se podría escribir administrator en un canal. Hoy las sobrescrituras no se
    // aplican (la autorización solo lee permisos a nivel de servidor), pero el día que se conecten
    // esto sería una escalada. Se cierra ahora.
    if (command.permissions() != null && command.permissions().contains(Permission.ADMINISTRATOR)) {
      permissionVerifier.requireGrantingAdministrator(channel.serverId(), actorUsername);
    }

    // Es la misma administración de roles que la ruta del servidor, con la sobrescritura de canal:
    // el rol tiene que estar al alcance del actor por jerarquía y cada permiso tiene que estar en
    // la unión de los suyos. Sin esto, manage_roles alcanzaba para tocar un rol por encima del
    // propio y para escribir cualquier permiso del catálogo.
    hierarchyChecker.ensureCanReorderRole(server, actorUsername, role);

    if (command.permissions() != null) {
      permissionVerifier.requireGrantablePermissions(server, actorUsername, command.permissions());
    }

    Set<Permission> permissions;
    if (command.permissions() == null) {
      permissions = currentPermissions(command.channelId(), command.roleId());
    } else {
      permissions =
          applyPermissions(
              command.channelId(), command.roleId(), command.permissions(), actorUsername);

      // Audit log: sobrescritura de permisos aplicada (la consulta sin cambios no audita).
      audit.log(
          ModerationAuditEntry.forChannelPermissionsOverride(
              channel.serverId(),
              actorUsername,
              ModerationAction.CHANNEL_PERMISSIONS_OVERRIDDEN,
              channel.channelId(),
              channel.name(),
              role.name(),
              clock.instant()));

      notifier.channelChanged(
          channel.serverId(),
          channel.channelId(),
          AuthorizationChangeReason.CHANNEL_PERMISSIONS_OVERRIDDEN);
    }

    return new ChannelRolePermissionsOverride(Set.of(), permissions);
  }

  /**
   * Estado inicial del editor de permisos del canal. Si todavía no hay ninguna fila de
   * sobrescritura para ese rol en ese canal, el rol rige por sus permisos del servidor: es lo que
   * la sobrescritura llega a pisar, y devolverlo vacío haría que la primera edición arrancara con
   * todo desmarcado. Si hay filas (aunque estén dadas de baja), manda la sobrescritura: una fila
   * revocada cuenta como denegación y distingue "denegar todo" de "heredar".
   */
  private Set<Permission> currentPermissions(UUID channelId, Long roleId) {
    List<ChannelRolePermission> existing =
        channelRolePermissionRepositoryPort.findAnyByChannelIdAndRoleId(channelId, roleId);

    Stream<Permission> effective =
        existing.isEmpty()
            ? rolePermissionRepositoryPort.findByRoleIdIn(List.of(roleId)).stream()
                .map(RolePermission::permission)
            : existing.stream()
                .filter(ChannelRolePermission::isActive)
                .map(ChannelRolePermission::permission);

    return effective.collect(Collectors.toCollection(() -> EnumSet.noneOf(Permission.class)));
  }

  /**
   * Deja al rol exactamente con los permisos indicados en ese canal: otorga los nuevos, revoca los
   * que sobran y reactiva los que ya existían dados de baja, porque esa fila sigue ocupando su
   * clave primaria.
   */
  private Set<Permission> applyPermissions(
      UUID channelId, Long roleId, Set<Permission> permissions, String actorUsername) {
    Map<Permission, ChannelRolePermission> existing = new HashMap<>();
    channelRolePermissionRepositoryPort
        .findAnyByChannelIdAndRoleId(channelId, roleId)
        .forEach(row -> existing.putIfAbsent(row.permission(), row));

    for (Permission permission : permissions) {
      ChannelRolePermission current = existing.get(permission);
      if (current == null) {
        channelRolePermissionRepositoryPort.save(
            ChannelRolePermission.grant(channelId, roleId, permission, actorUsername));
      } else if (!current.isActive()) {
        channelRolePermissionRepositoryPort.save(current.revive(actorUsername));
      }
    }

    existing.values().stream()
        .filter(ChannelRolePermission::isActive)
        .filter(row -> !permissions.contains(row.permission()))
        .forEach(row -> channelRolePermissionRepositoryPort.save(row.revoke(actorUsername)));

    if (permissions.isEmpty() && existing.isEmpty()) {
      // Una fila revocada funciona como marcador para distinguir "denegar todo"
      // de la ausencia de sobrescritura, que hereda los permisos globales.
      channelRolePermissionRepositoryPort.save(
          ChannelRolePermission.grant(channelId, roleId, Permission.VIEW_CHANNELS, actorUsername)
              .revoke(actorUsername));
    }

    return permissions;
  }
}
