package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ServerBan;
import java.util.List;
import java.util.UUID;

/** Bloqueos de ingreso de un servidor. La existencia de un registro es lo que impide volver. */
public interface ServerBanRepositoryPort {

  ServerBan save(ServerBan ban);

  boolean existsByServerIdAndUsername(UUID serverId, String username);

  /** Bans vigentes del servidor, del más reciente al más antiguo. */
  List<ServerBan> findByServerId(UUID serverId);

  void delete(UUID serverId, String username);
}
