package com.discordia.server.application.usecase.authorization;

import com.discordia.server.application.port.out.ChannelRolePermissionRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Baja los permisos de un usuario sobre su servidor a un canal puntual, aplicando los overrides por
 * rol del canal. Lo comparten la autorización de un canal y el listado de canales visibles, para
 * que Messaging vea exactamente el mismo resultado por las dos vías.
 */
@Component
public class ChannelPermissionResolver {

  private final MemberRoleRepositoryPort memberRoles;
  private final RolePermissionRepositoryPort rolePermissions;
  private final ChannelRolePermissionRepositoryPort channelRolePermissions;

  public ChannelPermissionResolver(
      MemberRoleRepositoryPort memberRoles,
      RolePermissionRepositoryPort rolePermissions,
      ChannelRolePermissionRepositoryPort channelRolePermissions) {
    this.memberRoles = memberRoles;
    this.rolePermissions = rolePermissions;
    this.channelRolePermissions = channelRolePermissions;
  }

  /**
   * {@code serverPermissions} es el resultado de {@link ServerPermissionVerifier#permissionsOf}: el
   * propietario y quien tiene {@code administrator} conservan todo; para el resto, cada rol aporta
   * los permisos de su override en el canal o, si no tiene override, los globales del rol.
   */
  public EffectivePermissions resolve(
      Channel channel, EffectivePermissions serverPermissions, String username) {
    if (serverPermissions.granted().contains(Permission.ADMINISTRATOR)) {
      return serverPermissions;
    }

    List<Long> roleIds =
        memberRoles
            .findByServerIdAndMemberUsernameAndDeletedAtIsNull(channel.serverId(), username)
            .stream()
            .map(MemberRole::roleId)
            .toList();

    Map<Long, List<ChannelRolePermission>> overridesByRole = new LinkedHashMap<>();
    Map<Long, List<Permission>> permissionsByRole = new LinkedHashMap<>();
    for (Long roleId : roleIds) {
      List<ChannelRolePermission> overrides =
          channelRolePermissions.findAnyByChannelIdAndRoleId(channel.channelId(), roleId);
      overridesByRole.put(roleId, overrides);
      if (overrides.isEmpty()) {
        permissionsByRole.put(
            roleId,
            rolePermissions.findByRoleIdIn(List.of(roleId)).stream()
                .map(RolePermission::permission)
                .toList());
      }
    }

    return applyRolePermissions(roleIds, permissionsByRole, overridesByRole);
  }

  /**
   * Resuelve los permisos de varios miembros sobre el mismo canal en lote. Aplica exactamente las
   * mismas reglas que {@link #resolve}: {@code administrator} conserva sus permisos, un rol con
   * cualquier sobrescritura en el canal reemplaza sus permisos globales por las filas vigentes de
   * la sobrescritura, y los roles sin sobrescritura aportan sus permisos globales.
   *
   * <p>{@code serverPermissionsByMember} debe venir de {@code
   * ServerPermissionVerifier#permissionsOfMembers}. Devuelve una entrada por miembro recibido.
   */
  public Map<String, EffectivePermissions> resolveForMembers(
      Channel channel, Map<String, EffectivePermissions> serverPermissionsByMember) {
    Map<String, List<Long>> roleIdsByMember =
        memberRoles.findByServerIdAndDeletedAtIsNull(channel.serverId()).stream()
            .collect(
                Collectors.groupingBy(
                    MemberRole::memberUsername,
                    Collectors.mapping(MemberRole::roleId, Collectors.toList())));

    List<Long> roleIds =
        roleIdsByMember.values().stream().flatMap(List::stream).distinct().toList();
    Map<Long, List<Permission>> permissionsByRole =
        rolePermissions.findByRoleIdIn(roleIds).stream()
            .collect(
                Collectors.groupingBy(
                    RolePermission::roleId,
                    Collectors.mapping(RolePermission::permission, Collectors.toList())));
    Map<Long, List<ChannelRolePermission>> overridesByRole =
        channelRolePermissions.findAnyByChannelId(channel.channelId()).stream()
            .collect(Collectors.groupingBy(ChannelRolePermission::roleId));

    Map<String, EffectivePermissions> resolved = new LinkedHashMap<>();
    for (Map.Entry<String, EffectivePermissions> entry : serverPermissionsByMember.entrySet()) {
      if (entry.getValue().granted().contains(Permission.ADMINISTRATOR)) {
        resolved.put(entry.getKey(), entry.getValue());
        continue;
      }
      resolved.put(
          entry.getKey(),
          applyRolePermissions(
              roleIdsByMember.getOrDefault(entry.getKey(), List.of()),
              permissionsByRole,
              overridesByRole));
    }
    return resolved;
  }

  private EffectivePermissions applyRolePermissions(
      List<Long> roleIds,
      Map<Long, List<Permission>> permissionsByRole,
      Map<Long, List<ChannelRolePermission>> overridesByRole) {
    EnumSet<Permission> granted = EnumSet.noneOf(Permission.class);

    for (Long roleId : roleIds) {
      List<ChannelRolePermission> overrides = overridesByRole.getOrDefault(roleId, List.of());
      if (overrides.isEmpty()) {
        permissionsByRole.getOrDefault(roleId, List.of()).forEach(granted::add);
      } else {
        overrides.stream()
            .filter(ChannelRolePermission::isActive)
            .map(ChannelRolePermission::permission)
            .forEach(granted::add);
      }
    }

    return EffectivePermissions.of(granted);
  }
}
