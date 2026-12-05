package com.discordia.server.adapter.out.persistence.ban;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Registro de ban de un usuario en un servidor. Su existencia es lo que impide volver a entrar por
 * invitación; el motivo se conserva para mostrar el estado vigente del ban.
 */
@Entity
@Table(name = "server_bans")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ServerBanEntity {

  @EmbeddedId private ServerBanId id;

  @Column(name = "banned_by", nullable = false, length = 22)
  private String bannedBy;

  @Column(name = "banned_at", nullable = false)
  private Instant bannedAt;

  @Column(name = "reason", length = 280)
  private String reason;

  public ServerBanEntity(ServerBanId id, String bannedBy, Instant bannedAt) {
    this(id, bannedBy, bannedAt, null);
  }
}
