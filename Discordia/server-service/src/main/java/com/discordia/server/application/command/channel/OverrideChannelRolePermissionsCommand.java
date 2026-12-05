package com.discordia.server.application.command.channel;

import com.discordia.server.domain.model.Permission;
import java.util.Set;
import java.util.UUID;

/**
 * Comando para sobrescribir los permisos de un rol en un canal específico. {@code permissions ==
 * null} significa "no tocar los permisos"; un set vacío significa "quitarle todos los permisos al
 * rol en ese canal".
 */
public record OverrideChannelRolePermissionsCommand(
    UUID channelId, Long roleId, Set<Permission> permissions) {

  public OverrideChannelRolePermissionsCommand {
    permissions = permissions == null ? null : Set.copyOf(permissions);
  }
}
