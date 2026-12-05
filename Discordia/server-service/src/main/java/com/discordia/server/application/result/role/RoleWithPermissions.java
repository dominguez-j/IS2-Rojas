package com.discordia.server.application.result.role;

import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Rol de servidor junto con los permisos vigentes que tiene asignados. Los casos de uso de roles
 * devuelven este resultado porque la API expone ambos datos en una misma respuesta.
 */
public record RoleWithPermissions(Role role, Set<Permission> permissions) {

  public RoleWithPermissions {
    // EnumSet inmutable: itera siempre en el orden del catálogo, así la respuesta de la API (y los
    // tests que la comparan) no dependen del orden interno del set que armó el caso de uso.
    Set<Permission> ordered = EnumSet.noneOf(Permission.class);
    if (permissions != null) {
      ordered.addAll(permissions);
    }
    permissions = Collections.unmodifiableSet(ordered);
  }
}
