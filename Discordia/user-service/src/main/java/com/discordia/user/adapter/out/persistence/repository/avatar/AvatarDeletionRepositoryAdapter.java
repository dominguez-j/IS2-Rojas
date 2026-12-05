package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarDeletionEntity;
import com.discordia.user.adapter.out.persistence.mapper.avatar.AvatarDeletionMapper;
import com.discordia.user.domain.model.AvatarDeletion;
import com.discordia.user.domain.port.out.AvatarDeletionRepositoryPort;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class AvatarDeletionRepositoryAdapter implements AvatarDeletionRepositoryPort {
  private final AvatarDeletionRepository repository;
  private final AvatarDeletionMapper mapper;

  public Optional<AvatarDeletion> findById(UUID id) {
    return repository.findById(id).map(mapper::toDomain);
  }

  @Override
  public Optional<AvatarDeletion> findByUploadId(UUID uploadId) {
    return repository.findByUploadIdAndWithdrawnAtIsNullOrderByDeletionIdAsc(uploadId).stream()
        .findFirst()
        .map(mapper::toDomain);
  }

  public Optional<AvatarDeletion> lockById(UUID id) {
    return repository
        .lockById(id)
        .filter(row -> row.getWithdrawnAt() == null)
        .map(mapper::toDomain);
  }

  public List<UUID> findDue(Instant now, int limit) {
    return repository.findDue(now, PageRequest.of(0, limit));
  }

  public void save(AvatarDeletion deletion) {
    var entity = repository.findById(deletion.deletionId()).orElseGet(AvatarDeletionEntity::new);
    mapper.update(deletion, entity);
    repository.saveAndFlush(entity);
  }
}
