package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.MessageUploadReservationEntity;
import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.model.valueObject.MessageUploadDestination;
import com.discordia.bis.application.model.valueObject.MessageUploadFinalization;
import com.discordia.bis.application.port.out.MessageUploadReservationRepository;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
class MessageUploadReservationRepositoryAdapter implements MessageUploadReservationRepository {
  private final MessageUploadReservationJpaRepository repository;

  @Override
  public void insertIfAbsent(
      MessageUploadReservation candidate, Optional<Instant> cleanupEligibleAt) {
    repository.insertIfAbsent(
        candidate.uploadId(),
        candidate.actorId(),
        candidate.idempotencyKey(),
        candidate.destination().serverId().orElse(null),
        candidate.destination().scopeId(),
        candidate.filename(),
        candidate.objectKey(),
        candidate.expiresAt(),
        cleanupEligibleAt.orElse(null));
  }

  @Override
  public Optional<MessageUploadReservation> find(String actorId, UUID idempotencyKey) {
    return repository
        .findByActorIdAndIdempotencyKey(actorId, idempotencyKey)
        .map(MessageUploadReservationRepositoryAdapter::toModel);
  }

  @Override
  public Optional<MessageUploadReservation> findOwned(UUID uploadId, String actorId) {
    return repository
        .findById(uploadId)
        .filter(row -> row.getActorId().equals(actorId))
        .map(MessageUploadReservationRepositoryAdapter::toModel);
  }

  @Override
  public Optional<MessageUploadReservation> findByUploadId(UUID uploadId) {
    return repository.findById(uploadId).map(MessageUploadReservationRepositoryAdapter::toModel);
  }

  @Override
  public Optional<MessageUploadReservation> lockByUploadId(UUID uploadId) {
    return repository
        .lockByUploadId(uploadId)
        .map(MessageUploadReservationRepositoryAdapter::toModel);
  }

  @Override
  public void close(UUID uploadId) {
    repository.getReferenceById(uploadId).close();
  }

  @Override
  public Optional<MessageUploadReservation> lockByObjectKey(String objectKey) {
    return repository
        .lockByObjectKey(objectKey)
        .map(MessageUploadReservationRepositoryAdapter::toModel);
  }

  @Override
  public void saveFinalization(UUID uploadId, MessageUploadFinalization finalization) {
    var object = finalization.object();
    repository
        .getReferenceById(uploadId)
        .recordFinalization(
            object.bucket(),
            object.generation(),
            finalization.sizeBytes(),
            finalization.createdAt());
  }

  private static MessageUploadReservation toModel(MessageUploadReservationEntity row) {
    var finalization =
        Optional.ofNullable(row.getConfirmedGeneration())
            .map(
                generation ->
                    new MessageUploadFinalization(
                        new ObjectVersion(row.getConfirmedBucket(), row.getObjectKey(), generation),
                        row.getConfirmedSizeBytes(),
                        row.getObjectCreatedAt()));
    return new MessageUploadReservation(
        row.getUploadId(),
        row.getActorId(),
        row.getIdempotencyKey(),
        new MessageUploadDestination(Optional.ofNullable(row.getServerId()), row.getScopeId()),
        row.getFilename(),
        row.getObjectKey(),
        row.getExpiresAt(),
        row.isClosed(),
        finalization);
  }
}
