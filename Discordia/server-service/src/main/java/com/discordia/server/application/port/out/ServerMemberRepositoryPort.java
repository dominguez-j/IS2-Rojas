package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ServerMember;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServerMemberRepositoryPort {
  ServerMember save(ServerMember member);

  List<ServerMember> findByServerId(UUID serverId);

  List<String> findUsernamesAfter(UUID serverId, String cursor, int limit);

  List<ServerMember> findByUsername(String username);

  List<UUID> findActiveServerIdsByUsername(String username);

  boolean existsByServerIdAndUsername(UUID serverId, String username);

  /** Elimina la membresía y, con ella, las asignaciones de roles que la referencia. */
  void delete(UUID serverId, String username);

  Optional<ServerMember> findByServerIdAndUsername(UUID serverId, String username);
}
