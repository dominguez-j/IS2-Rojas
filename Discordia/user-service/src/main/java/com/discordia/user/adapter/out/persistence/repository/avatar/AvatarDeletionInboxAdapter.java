package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarDeletionInboxEntity;
import com.discordia.user.domain.port.out.AvatarDeletionInboxPort;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class AvatarDeletionInboxAdapter implements AvatarDeletionInboxPort {
  private final AvatarDeletionInboxRepository repository;

  public Optional<UUID> findProcessedDeletion(UUID eventId) {
    return repository.findById(eventId).map(AvatarDeletionInboxEntity::getDeletionId);
  }

  public void recordProcessed(UUID eventId, UUID deletionId, Instant processedAt) {
    repository.insertReceipt(eventId, deletionId, processedAt);
  }
}
