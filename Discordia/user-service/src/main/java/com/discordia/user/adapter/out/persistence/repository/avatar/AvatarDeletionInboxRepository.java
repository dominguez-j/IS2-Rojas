package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarDeletionInboxEntity;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface AvatarDeletionInboxRepository
    extends JpaRepository<AvatarDeletionInboxEntity, UUID> {
  @Modifying
  @Query(
      value =
          "INSERT INTO avatar_deletion_inbox(event_id, deletion_id, processed_at) VALUES (:eventId, :deletionId, :processedAt)",
      nativeQuery = true)
  void insertReceipt(
      @Param("eventId") UUID eventId,
      @Param("deletionId") UUID deletionId,
      @Param("processedAt") Instant processedAt);
}
