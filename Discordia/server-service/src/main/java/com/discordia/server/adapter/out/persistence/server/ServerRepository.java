package com.discordia.server.adapter.out.persistence.server;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ServerRepository extends JpaRepository<ServerEntity, UUID> {
  Optional<ServerEntity> findByServerIdAndDeletedAtIsNull(UUID serverId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select server from ServerEntity server "
          + "where server.serverId = :serverId and server.deletedAt is null")
  Optional<ServerEntity> findByServerIdAndDeletedAtIsNullForUpdate(
      @Param("serverId") UUID serverId);

  List<ServerEntity> findByDeletedAtIsNull();

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select server from ServerEntity server "
          + "where server.serverId = :serverId and server.deletedAt is null")
  Optional<ServerEntity> findActiveByIdForUpdate(@Param("serverId") UUID serverId);

  List<ServerEntity> findByServerIdInAndDeletedAtIsNull(List<UUID> serverIds);

  @Query(
      value =
          """
          SELECT server.serverId AS serverId,
                 server.name AS name,
                 server.ownerUsername AS ownerUsername,
                 COUNT(member.id.username) AS memberCount,
                 server.createdAt AS createdAt
          FROM ServerEntity server
          LEFT JOIN ServerMemberEntity member ON member.id.serverId = server.serverId
          WHERE server.deletedAt IS NULL
            AND LOWER(server.name) LIKE LOWER(CONCAT('%', :query, '%'))
          GROUP BY server.serverId, server.name, server.ownerUsername, server.createdAt
          """,
      countQuery =
          """
          SELECT COUNT(server)
          FROM ServerEntity server
          WHERE server.deletedAt IS NULL
            AND LOWER(server.name) LIKE LOWER(CONCAT('%', :query, '%'))
          """)
  Page<AdminServerProjection> searchForAdministration(
      @Param("query") String query, Pageable pageable);

  @Modifying
  @Query("delete from ServerEntity server where server.serverId = :serverId")
  int hardDeleteByServerId(@Param("serverId") UUID serverId);
}
