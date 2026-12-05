package com.discordia.server.domain.model;

import java.time.Instant;

/**
 * Otorgamiento de un permiso a un rol de servidor. Es un agregado independiente de {@link Role}: al
 * borrar un rol no se borran sus permisos, solo las asignaciones vigentes dejan de tener efecto.
 *
 * <p>La clave primaria es (role_id, permission_code) y el borrado es lógico, así que una otorgación
 * dada de baja sigue ocupando esa clave. Por eso {@link #revive} es la única forma de volver a dar
 * un permiso previamente quitado, en lugar de insertar una fila nueva.
 */
public record RolePermission(
    Long roleId,
    Permission permission,
    Instant createdAt,
    String createdBy,
    Instant updatedAt,
    String updatedBy,
    Instant deletedAt,
    String deletedBy) {

  public static RolePermission grant(Long roleId, Permission permission, String actorUsername) {
    String actor = new Username(actorUsername).value();
    Instant now = Instant.now();
    return new RolePermission(roleId, permission, now, actor, now, actor, null, null);
  }

  public boolean isActive() {
    return deletedAt == null;
  }

  /** Quita el permiso al rol sin ocupar la fila, para poder reactivarla más adelante. */
  public RolePermission revoke(String actorUsername) {
    String actor = new Username(actorUsername).value();
    Instant now = Instant.now();
    return new RolePermission(roleId, permission, createdAt, createdBy, now, actor, now, actor);
  }

  /** Reactiva una otorgación dada de baja en lugar de insertar una fila nueva. */
  public RolePermission revive(String actorUsername) {
    String actor = new Username(actorUsername).value();
    return new RolePermission(
        roleId, permission, createdAt, createdBy, Instant.now(), actor, null, null);
  }
}
