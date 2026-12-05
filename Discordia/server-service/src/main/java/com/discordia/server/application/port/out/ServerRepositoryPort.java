package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.Server;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServerRepositoryPort {
  Server save(Server server);

  Optional<Server> findById(UUID serverId);

  Optional<Server> findByIdForUpdate(UUID serverId);

  List<Server> findAllActive();

  List<Server> findAllActiveByIdIn(List<UUID> serverIds);
}
