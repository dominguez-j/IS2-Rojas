package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.role.PermissionInvalidException;
import java.util.Arrays;

/**
 * Permiso local otorgable a un rol de un servidor. El catálogo vive también en la tabla {@code
 * permissions} (V8) porque {@code permissions_roles} tiene una foreign key hacia ella, así que
 * ambos deben mantenerse sincronizados.
 *
 * <p>{@link #code()} es el identificador que viaja por la API y el que usa el cliente; el nombre de
 * la constante es solo Java.
 */
public enum Permission {
  VIEW_CHANNELS("view_channels"),
  SEND_MESSAGES("send_messages"),
  CONNECT("connect"),
  ADD_REACTIONS("add_reactions"),
  MANAGE_MESSAGES("manage_messages"),
  MANAGE_CHANNELS("manage_channels"),
  MANAGE_CATEGORIES("manage_categories"),
  MANAGE_ROLES("manage_roles"),
  KICK_MEMBERS("kick_members"),
  BAN_MEMBERS("ban_members"),
  MUTE_MEMBERS("mute_members"),
  VIEW_AUDIT_LOG("view_audit_log"),
  MANAGE_REPORTS("manage_reports"),
  MANAGE_EMOJIS("manage_emojis"),
  MENTION_EVERYONE("mention_everyone"),
  ADMINISTRATOR("administrator");

  private final String code;

  Permission(String code) {
    this.code = code;
  }

  public String code() {
    return code;
  }

  public static Permission fromCode(String code) {
    return Arrays.stream(values())
        .filter(permission -> permission.code.equals(code))
        .findFirst()
        .orElseThrow(() -> new PermissionInvalidException("Unknown permission '" + code + "'"));
  }
}
