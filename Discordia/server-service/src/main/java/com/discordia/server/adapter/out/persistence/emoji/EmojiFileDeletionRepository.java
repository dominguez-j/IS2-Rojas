package com.discordia.server.adapter.out.persistence.emoji;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface EmojiFileDeletionRepository extends JpaRepository<EmojiFileDeletionEntity, UUID> {

  boolean existsByEmojiId(UUID emojiId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select d from EmojiFileDeletionEntity d where d.deletionId = :deletionId")
  Optional<EmojiFileDeletionEntity> findByIdForUpdate(@Param("deletionId") UUID deletionId);

  /** Con varias instancias, cada una reclama filas distintas y ninguna repite un reintento. */
  @Query(
      value =
          """
          SELECT *
          FROM emoji_file_deletions
          WHERE completed_at IS NULL
            AND requested_at < :limit
            AND not_before < :limit
          ORDER BY requested_at ASC
          LIMIT :batchSize
          FOR UPDATE SKIP LOCKED
          """,
      nativeQuery = true)
  List<EmojiFileDeletionEntity> findUnconfirmedRequestedBefore(
      @Param("limit") Instant limit, @Param("batchSize") int batchSize);
}
