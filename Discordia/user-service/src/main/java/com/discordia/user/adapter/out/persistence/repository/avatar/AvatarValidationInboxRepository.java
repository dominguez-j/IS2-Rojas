package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarValidationInboxEntity;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AvatarValidationInboxRepository
    extends JpaRepository<AvatarValidationInboxEntity, UUID> {
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          "INSERT INTO avatar_validation_inbox(event_id, upload_id, processed_at) VALUES (:eventId, :uploadId, :processedAt)",
      nativeQuery = true)
  void insertReceipt(
      @Param("eventId") UUID eventId,
      @Param("uploadId") UUID uploadId,
      @Param("processedAt") Instant processedAt);
}
