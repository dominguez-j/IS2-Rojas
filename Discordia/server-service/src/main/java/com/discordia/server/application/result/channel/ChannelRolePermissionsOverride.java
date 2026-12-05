package com.discordia.server.application.result.channel;

import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.Permission;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Sobrescritura de permisos de un rol en un canal específico. Los casos de uso devuelven este
 * resultado porque la API expone ambos datos en una misma respuesta.
 */
public record ChannelRolePermissionsOverride(
    Set<ChannelRolePermission> overrides, Set<Permission> permissions) {

  public ChannelRolePermissionsOverride {
    Set<Permission> ordered = EnumSet.noneOf(Permission.class);
    if (permissions != null) {
      ordered.addAll(permissions);
    }
    permissions = Collections.unmodifiableSet(ordered);
  }
}
