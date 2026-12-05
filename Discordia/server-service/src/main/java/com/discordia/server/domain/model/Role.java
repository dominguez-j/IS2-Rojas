package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.role.RoleNameInvalidException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Rol local de un servidor. Es una entidad con invariantes: el nombre y el color se normalizan al
 * construirse y las transiciones no admiten valores inválidos.
 */
public record Role(
    Long roleId,
    UUID serverId,
    String name,
    String color,
    int position,
    Instant createdAt,
    String createdBy,
    Instant updatedAt,
    String updatedBy,
    Instant deletedAt,
    String deletedBy) {

  public static final int MAX_NAME_LENGTH = 30;
  public static final String EVERYONE_NAME = "@everyone";
  public static final int EVERYONE_POSITION = 0;

  /**
   * Permisos fijos de @everyone: ver canales, escribir, reaccionar y conectarse a los canales de
   * voz. No se editan ni por API ni por pantalla; el resto de permisos queda bloqueado para ese
   * rol.
   */
  public static final Set<Permission> EVERYONE_DEFAULT_PERMISSIONS =
      Set.of(
          Permission.VIEW_CHANNELS,
          Permission.SEND_MESSAGES,
          Permission.ADD_REACTIONS,
          Permission.CONNECT);

  /** Permisos que todo rol nuevo recibe por defecto al crearse. */
  public static final Set<Permission> DEFAULT_ROLE_PERMISSIONS =
      Set.of(
          Permission.VIEW_CHANNELS,
          Permission.SEND_MESSAGES,
          Permission.ADD_REACTIONS,
          Permission.CONNECT);

  public Role {
    if (name != null) {
      name = name.trim();
    }
    if (color != null) {
      color = new RoleColor(color).value();
    }
  }

  public static Role create(
      UUID serverId, String name, String color, int position, String actorUsername) {
    String actor = new Username(actorUsername).value();
    Instant now = Instant.now();
    return new Role(
        null,
        serverId,
        validName(name),
        new RoleColor(color).value(),
        position,
        now,
        actor,
        now,
        actor,
        null,
        null);
  }

  public Role rename(String newName, String actorUsername) {
    String actor = new Username(actorUsername).value();
    return new Role(
        roleId,
        serverId,
        validName(newName),
        color,
        position,
        createdAt,
        createdBy,
        Instant.now(),
        actor,
        deletedAt,
        deletedBy);
  }

  public Role recolor(String newColor, String actorUsername) {
    String actor = new Username(actorUsername).value();
    return new Role(
        roleId,
        serverId,
        name,
        new RoleColor(newColor).value(),
        position,
        createdAt,
        createdBy,
        Instant.now(),
        actor,
        deletedAt,
        deletedBy);
  }

  public Role withPosition(int newPosition, String actorUsername) {
    String actor = new Username(actorUsername).value();
    return new Role(
        roleId,
        serverId,
        name,
        color,
        newPosition,
        createdAt,
        createdBy,
        Instant.now(),
        actor,
        deletedAt,
        deletedBy);
  }

  public Role markDeleted(String actorUsername) {
    String actor = new Username(actorUsername).value();
    Instant now = Instant.now();
    return new Role(
        roleId, serverId, name, color, position, createdAt, createdBy, now, actor, now, actor);
  }

  private static String validName(String name) {
    String trimmed = name == null ? null : name.trim();
    if (trimmed == null || trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
      throw new RoleNameInvalidException(
          "Role name must be between 1 and " + MAX_NAME_LENGTH + " characters");
    }
    return trimmed;
  }

  public boolean isEveryoneRole() {
    return EVERYONE_NAME.equalsIgnoreCase(name) && position == EVERYONE_POSITION;
  }
}
