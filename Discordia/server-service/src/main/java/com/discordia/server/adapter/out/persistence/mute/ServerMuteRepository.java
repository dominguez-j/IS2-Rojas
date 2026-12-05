package com.discordia.server.adapter.out.persistence.mute;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ServerMuteRepository extends JpaRepository<ServerMuteEntity, ServerMuteId> {

  boolean existsByIdServerIdAndIdUsername(UUID serverId, String username);

  /** Silencios vigentes del servidor (cuyo vencimiento todavía no llegó), del más reciente. */
  @Query(
      """
      SELECT m FROM ServerMuteEntity m
      WHERE m.id.serverId = :serverId AND m.mutedUntil > :now
      ORDER BY m.mutedAt DESC
      """)
  List<ServerMuteEntity> findActiveByServerId(
      @Param("serverId") UUID serverId, @Param("now") Instant now);
}
