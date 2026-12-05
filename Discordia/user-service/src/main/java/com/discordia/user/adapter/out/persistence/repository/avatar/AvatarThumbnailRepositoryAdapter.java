package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.mapper.avatar.AvatarThumbnailMapper;
import com.discordia.user.domain.model.AvatarThumbnail;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.AvatarThumbnailRepositoryPort;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AvatarThumbnailRepositoryAdapter implements AvatarThumbnailRepositoryPort {
  private final AvatarThumbnailRepository repository;
  private final AvatarThumbnailMapper mapper;

  @Override
  public Optional<AvatarThumbnail> findById(UUID uploadId) {
    return repository.findById(uploadId).map(mapper::toDomain);
  }

  @Override
  public void save(AvatarThumbnail thumbnail) {
    repository.saveAndFlush(mapper.toEntity(thumbnail));
  }

  @Override
  public List<UUID> findUploadIdsByOwner(Username owner) {
    return repository.findUploadIdsByOwner(owner.value());
  }
}
