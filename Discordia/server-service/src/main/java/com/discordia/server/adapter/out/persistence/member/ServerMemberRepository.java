package com.discordia.server.adapter.out.persistence.member;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ServerMemberRepository extends JpaRepository<ServerMemberEntity, ServerMemberId> {
  List<ServerMemberEntity> findByIdServerId(UUID serverId);

  @Query(
      """
      select m.id.username from ServerMemberEntity m
      where m.id.serverId = :serverId and m.id.username > coalesce(:cursor, '')
      order by m.id.username
      """)
  List<String> findUsernamesAfter(
      @Param("serverId") UUID serverId,
      @Param("cursor") String cursor,
      org.springframework.data.domain.Pageable page);

  List<ServerMemberEntity> findByIdUsername(String username);

  @Query(
      """
      select m.id.serverId
      from ServerMemberEntity m, ServerEntity s
      where m.id.serverId = s.serverId
        and m.id.username = :username
        and s.deletedAt is null
      order by m.id.serverId
      """)
  List<UUID> findActiveServerIdsByUsername(@Param("username") String username);
}
