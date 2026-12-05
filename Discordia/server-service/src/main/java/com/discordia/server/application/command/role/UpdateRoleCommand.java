package com.discordia.server.application.command.role;

import com.discordia.server.domain.model.Permission;
import java.util.Set;

/**
 * Campos mutables de un rol. {@code permissions == null} significa "no tocar los permisos"; un set
 * vacío significa "quitarle todos los permisos al rol".
 */
public record UpdateRoleCommand(
    Long roleId, String name, String color, Integer position, Set<Permission> permissions) {

  public UpdateRoleCommand {
    permissions = permissions == null ? null : Set.copyOf(permissions);
  }
}
