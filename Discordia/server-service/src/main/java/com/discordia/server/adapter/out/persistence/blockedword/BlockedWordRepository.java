package com.discordia.server.adapter.out.persistence.blockedword;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface BlockedWordRepository extends JpaRepository<BlockedWordEntity, BlockedWordId> {

  @Query(
      """
      SELECT b FROM BlockedWordEntity b
      WHERE b.id.serverId = :serverId
      ORDER BY b.id.word ASC
      """)
  List<BlockedWordEntity> findByServerIdOrdered(@Param("serverId") UUID serverId);

  @Modifying
  @Query("DELETE FROM BlockedWordEntity b WHERE b.id.serverId = :serverId")
  void deleteByServerId(@Param("serverId") UUID serverId);
}
