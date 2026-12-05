package com.discordia.server.domain.model;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Silencio temporal de un usuario en un servidor. Mientras {@code mutedUntil} está en el futuro, el
 * miembro no puede enviar mensajes; al vencer, recupera la capacidad sin intervención manual.
 *
 * <p>Registra el efecto sobre la participación, no una sanción auditable: esa responsabilidad es de
 * Moderation, según {@code ARCHITECTURE.md}, así que aquí no se guarda motivo ni historial.
 */
public record ServerMute(
    UUID serverId, String username, String mutedBy, Instant mutedAt, Instant mutedUntil) {

  /**
   * Lo que un silencio vigente revoca, sin tocar el resto de los permisos del miembro: el envío de
   * mensajes, las reacciones y la conexión a los canales de voz. Lo consumen los permisos efectivos
   * del servidor y la autorización por canal, porque el silencio atraviesa los overrides de canal.
   */
  public static final Set<Permission> REVOKED_PERMISSIONS =
      Set.of(Permission.SEND_MESSAGES, Permission.ADD_REACTIONS, Permission.CONNECT);

  public ServerMute {
    username = new Username(username).value();
    mutedBy = new Username(mutedBy).value();
    if (mutedAt == null || mutedUntil == null) {
      throw new IllegalArgumentException("Mute timestamps are required");
    }
    if (!mutedUntil.isAfter(mutedAt)) {
      throw new IllegalArgumentException("Mute must end after it starts");
    }
  }

  public static ServerMute of(
      UUID serverId, String username, String mutedBy, Instant mutedAt, Instant mutedUntil) {
    return new ServerMute(serverId, username, mutedBy, mutedAt, mutedUntil);
  }

  /** El silencio sigue vigente en el instante dado. */
  public boolean isActiveAt(Instant now) {
    return mutedUntil.isAfter(now);
  }
}
