package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ServerMute;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Silencios temporales de un servidor. La vigencia la resuelve el dominio por {@code mutedUntil}.
 */
public interface ServerMuteRepositoryPort {

  ServerMute save(ServerMute mute);

  boolean existsByServerIdAndUsername(UUID serverId, String username);

  /** Silencio vigente del miembro en el instante dado, o vacío si no está silenciado. */
  java.util.Optional<ServerMute> findActive(UUID serverId, String username, Instant now);

  /** Silencios vigentes del servidor, del más reciente al más antiguo. */
  List<ServerMute> findActiveByServerId(UUID serverId, Instant now);

  void delete(UUID serverId, String username);
}
