package com.discordia.server.adapter.out.persistence.emoji;

import com.discordia.server.domain.model.EmojiStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ServerEmojiRepository extends JpaRepository<ServerEmojiEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select emoji from ServerEmojiEntity emoji where emoji.emojiId = :emojiId")
  Optional<ServerEmojiEntity> findByIdForUpdate(@Param("emojiId") UUID emojiId);

  Optional<ServerEmojiEntity> findByEmojiIdAndServerIdAndStatusAndDeletedAtIsNull(
      UUID emojiId, UUID serverId, EmojiStatus status);

  List<ServerEmojiEntity> findByServerIdOrderByCreatedAtAsc(UUID serverId);

  long countByServerIdAndStatusInAndDeletedAtIsNull(
      UUID serverId, Collection<EmojiStatus> statuses);

  boolean existsByServerIdAndNameIgnoreCaseAndStatusInAndDeletedAtIsNull(
      UUID serverId, String name, Collection<EmojiStatus> statuses);

  List<ServerEmojiEntity> findByStatusAndUploadExpiresAtBeforeOrderByUploadExpiresAtAsc(
      EmojiStatus status, Instant limit, Pageable page);
}
