package com.discordia.server.adapter.out.persistence.blockedword;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Clave compuesta de una palabra prohibida: el servidor y la palabra normalizada. */
@Embeddable
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BlockedWordId implements Serializable {

  @Column(name = "server_id", nullable = false)
  private UUID serverId;

  @Column(name = "word", nullable = false, length = 64)
  private String word;
}
