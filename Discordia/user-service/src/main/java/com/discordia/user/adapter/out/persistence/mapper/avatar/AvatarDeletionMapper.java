package com.discordia.user.adapter.out.persistence.mapper.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarDeletionEntity;
import com.discordia.user.domain.model.AvatarDeletion;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public final class AvatarDeletionMapper {
  private final ObjectMapper json;

  public AvatarDeletion toDomain(AvatarDeletionEntity entity) {
    return new AvatarDeletion(
        entity.getDeletionId(),
        entity.getUploadId(),
        entity.getReason(),
        entity.getNotBefore(),
        entity.getRequestNumber(),
        entity.getEventId(),
        entity.getRetryAfter(),
        entity.getCompletedAt());
  }

  public void update(AvatarDeletion deletion, AvatarDeletionEntity entity) {
    entity.setDeletionId(deletion.deletionId());
    entity.setUploadId(deletion.uploadId());
    // Conservar las referencias históricas para auditoría; no se utilizan en el contrato v3.
    if (entity.getObjects() == null) entity.setObjects("[]");
    entity.setReason(deletion.reason());
    entity.setNotBefore(deletion.notBefore());
    entity.setRequestNumber(deletion.requestNumber());
    entity.setEventId(deletion.eventId());
    entity.setRetryAfter(deletion.retryAfter());
    entity.setCompletedAt(deletion.completedAt());
  }
}
