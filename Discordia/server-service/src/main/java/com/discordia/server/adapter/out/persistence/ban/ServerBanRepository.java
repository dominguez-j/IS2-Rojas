package com.discordia.server.adapter.out.persistence.ban;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ServerBanRepository extends JpaRepository<ServerBanEntity, ServerBanId> {
  boolean existsByIdServerIdAndIdUsername(UUID serverId, String username);

  /** Bans del servidor ordenados del más reciente al más antiguo. */
  List<ServerBanEntity> findByIdServerIdOrderByBannedAtDesc(UUID serverId);
}
