package com.discordia.server.adapter.out.persistence.mute;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Silencio temporal de un usuario en un servidor. La vigencia la define {@code mutedUntil}; cuando
 * vence, la fila deja de ser efectiva aunque siga presente.
 */
@Entity
@Table(name = "server_mutes")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ServerMuteEntity {

  @EmbeddedId private ServerMuteId id;

  @Column(name = "muted_by", nullable = false, length = 22)
  private String mutedBy;

  @Column(name = "muted_at", nullable = false)
  private Instant mutedAt;

  @Column(name = "muted_until", nullable = false)
  private Instant mutedUntil;
}
