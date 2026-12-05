package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarThumbnailInboxEntity;
import com.discordia.user.domain.port.out.AvatarThumbnailInboxPort;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AvatarThumbnailInboxAdapter implements AvatarThumbnailInboxPort {
  private final AvatarThumbnailInboxRepository repository;

  @Override
  public Optional<UUID> findProcessedUpload(UUID eventId) {
    return repository.findById(eventId).map(AvatarThumbnailInboxEntity::getUploadId);
  }

  @Override
  public void recordProcessed(UUID eventId, UUID uploadId, Instant processedAt) {
    // Insert only: a racing event must never merge over another upload's receipt.
    repository.insertReceipt(eventId, uploadId, processedAt);
  }
}
