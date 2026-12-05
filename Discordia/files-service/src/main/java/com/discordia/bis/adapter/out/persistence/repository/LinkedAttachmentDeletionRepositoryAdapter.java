package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.LinkedAttachmentDeletionEntity;
import com.discordia.bis.application.model.valueObject.LinkedAttachmentDeletion;
import com.discordia.bis.application.port.out.LinkedAttachmentDeletionRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.linked-deletion.enabled", havingValue = "true")
public class LinkedAttachmentDeletionRepositoryAdapter
    implements LinkedAttachmentDeletionRepository {
  private final LinkedAttachmentDeletionJpaRepository deletions;
  private final AttachmentCleanupDispatchJpaRepository cleanup;

  @Override
  public boolean admit(LinkedAttachmentDeletion command, boolean authorized) {
    return deletions.insertIfAbsent(
            command.deletionId(),
            command.uploadId(),
            command.messageId(),
            command.actorId(),
            command.scopeType(),
            command.scopeId(),
            authorized ? null : "FAILED")
        == 1;
  }

  @Override
  public Optional<Record> find(UUID deletionId) {
    return deletions.findById(deletionId).map(LinkedAttachmentDeletionRepositoryAdapter::toRecord);
  }

  @Override
  public boolean openCleanup(UUID uploadId) {
    return cleanup.openCleanup(uploadId) == 1;
  }

  @Override
  public List<Record> complete(UUID uploadId) {
    return deletions.complete(uploadId).stream()
        .map(LinkedAttachmentDeletionRepositoryAdapter::toRecord)
        .toList();
  }

  private static Record toRecord(LinkedAttachmentDeletionEntity entity) {
    return new Record(
        new LinkedAttachmentDeletion(
            entity.getDeletionId(),
            entity.getUploadId(),
            entity.getMessageId(),
            entity.getActorId(),
            entity.getScopeType(),
            entity.getScopeId()),
        Optional.ofNullable(entity.getResult()));
  }
}
