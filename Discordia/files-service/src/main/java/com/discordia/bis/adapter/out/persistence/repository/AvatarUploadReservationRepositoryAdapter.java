package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.adapter.out.persistence.entity.AvatarUploadReservationEntity;
import com.discordia.bis.application.model.AvatarUploadReservation;
import com.discordia.bis.application.port.out.AvatarUploadReservationRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
class AvatarUploadReservationRepositoryAdapter implements AvatarUploadReservationRepository {
  private final AvatarUploadReservationJpaRepository repository;

  @Override
  public void insertIfAbsent(AvatarUploadReservation candidate) {
    repository.insertIfAbsent(
        candidate.uploadId(),
        candidate.owner(),
        candidate.idempotencyKey(),
        candidate.contentType(),
        candidate.objectKey(),
        candidate.expiresAt(),
        candidate.createdAt());
  }

  @Override
  public Optional<AvatarUploadReservation> find(String owner, UUID idempotencyKey) {
    return repository
        .findByOwnerAndIdempotencyKey(owner, idempotencyKey)
        .map(AvatarUploadReservationRepositoryAdapter::toModel);
  }

  private static AvatarUploadReservation toModel(AvatarUploadReservationEntity row) {
    return new AvatarUploadReservation(
        row.getUploadId(),
        row.getOwner(),
        row.getIdempotencyKey(),
        row.getContentType(),
        row.getObjectKey(),
        row.getExpiresAt(),
        row.getCreatedAt());
  }
}
