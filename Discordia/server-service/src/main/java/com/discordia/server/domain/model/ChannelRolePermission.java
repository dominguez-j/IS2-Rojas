package com.discordia.server.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Sobrescritura de permisos de un rol en un canal específico. Es un agregado independiente de
 * {@link RolePermission}: la sobrescritura solo aplica al canal indicado y no modifica los permisos
 * generales del rol en el resto del servidor.
 *
 * <p>La clave primaria es (channel_id, role_id, permission_code) y el borrado es lógico, así que
 * una sobrescritura dada de baja sigue ocupando esa clave. Por eso {@link #revive} es la única
 * forma de volver a dar un permiso previamente quitado, en lugar de insertar una fila nueva.
 */
public record ChannelRolePermission(
    UUID channelId,
    Long roleId,
    Permission permission,
    Instant createdAt,
    String createdBy,
    Instant updatedAt,
    String updatedBy,
    Instant deletedAt,
    String deletedBy) {

  public static ChannelRolePermission grant(
      UUID channelId, Long roleId, Permission permission, String actorUsername) {
    String actor = new Username(actorUsername).value();
    Instant now = Instant.now();
    return new ChannelRolePermission(
        channelId, roleId, permission, now, actor, now, actor, null, null);
  }

  public boolean isActive() {
    return deletedAt == null;
  }

  /**
   * Quita el permiso al rol en ese canal sin ocupar la fila, para poder reactivarla más adelante.
   */
  public ChannelRolePermission revoke(String actorUsername) {
    String actor = new Username(actorUsername).value();
    Instant now = Instant.now();
    return new ChannelRolePermission(
        channelId, roleId, permission, createdAt, createdBy, now, actor, now, actor);
  }

  /** Reactiva una otorgación dada de baja en lugar de insertar una fila nueva. */
  public ChannelRolePermission revive(String actorUsername) {
    String actor = new Username(actorUsername).value();
    return new ChannelRolePermission(
        channelId, roleId, permission, createdAt, createdBy, Instant.now(), actor, null, null);
  }
}
