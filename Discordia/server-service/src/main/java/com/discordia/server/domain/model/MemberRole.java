package com.discordia.server.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Asignación de un rol de servidor a un miembro. Es un agregado independiente de {@link Role}: al
 * borrar un rol no se borran los miembros, sino sus asignaciones.
 *
 * <p>La clave primaria es (server_id, member_username, role_id) y el borrado es lógico, así que una
 * asignación dada de baja sigue ocupando esa clave. Por eso {@link #revive} es la única forma de
 * volver a asignar un rol previamente quitado, en lugar de insertar una fila nueva.
 */
public record MemberRole(
    UUID serverId,
    String memberUsername,
    Long roleId,
    Instant createdAt,
    String createdBy,
    Instant updatedAt,
    String updatedBy,
    Instant deletedAt,
    String deletedBy) {

  public MemberRole {
    memberUsername = new Username(memberUsername).value();
  }

  public static MemberRole assign(
      UUID serverId, String memberUsername, Long roleId, String actorUsername) {
    String actor = new Username(actorUsername).value();
    Instant now = Instant.now();
    return new MemberRole(
        serverId, new Username(memberUsername).value(), roleId, now, actor, now, actor, null, null);
  }

  public boolean isActive() {
    return deletedAt == null;
  }

  public MemberRole markDeleted(String actorUsername) {
    String actor = new Username(actorUsername).value();
    Instant now = Instant.now();
    return new MemberRole(
        serverId, memberUsername, roleId, createdAt, createdBy, now, actor, now, actor);
  }

  /** Reactiva una asignación dada de baja en lugar de insertar una fila nueva. */
  public MemberRole revive(String actorUsername) {
    String actor = new Username(actorUsername).value();
    return new MemberRole(
        serverId, memberUsername, roleId, createdAt, createdBy, Instant.now(), actor, null, null);
  }
}
