package com.discordia.server.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Bloqueo de un usuario en un servidor. Además de quitar la membresía, impide volver a entrar por
 * invitación mientras esté vigente; levantar el ban elimina este registro.
 *
 * <p>Registra el efecto sobre la membresía y el motivo vigente del ban.
 */
public record ServerBan(
    UUID serverId, String username, String bannedBy, Instant bannedAt, String reason) {

  public ServerBan {
    username = new Username(username).value();
    bannedBy = new Username(bannedBy).value();
    if (bannedAt == null) {
      throw new IllegalArgumentException("Ban timestamp is required");
    }
    reason = reason == null || reason.isBlank() ? null : reason.trim();
    if (reason != null && reason.length() > 280) {
      throw new IllegalArgumentException("Ban reason cannot exceed 280 characters");
    }
  }

  public static ServerBan of(UUID serverId, String username, String bannedBy, Instant bannedAt) {
    return of(serverId, username, bannedBy, bannedAt, null);
  }

  public static ServerBan of(
      UUID serverId, String username, String bannedBy, Instant bannedAt, String reason) {
    return new ServerBan(serverId, username, bannedBy, bannedAt, reason);
  }
}
