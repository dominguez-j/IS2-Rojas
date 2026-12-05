package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.mapper.avatar.AvatarUploadMapper;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.AvatarUpload;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class AvatarUploadRepositoryAdapter implements AvatarUploadRepositoryPort {
  private final AvatarUploadRepository repository;
  private final UserRepository users;
  private final AvatarUploadMapper mapper;

  @Override
  public boolean lockOwner(Username owner) {
    return users
            .findLockedByUsername(owner.value())
            .orElseThrow(() -> new ProfileNotFoundException("Profile owner not found"))
            .getDeletedAt()
        == null;
  }

  @Override
  public long nextRequestSequence(Username owner) {
    return Math.incrementExact(repository.lastSequence(owner.value()));
  }

  @Override
  public void save(AvatarUpload upload) {
    repository.saveAndFlush(mapper.toEntity(upload));
  }

  @Override
  public Optional<AvatarUpload> findById(UUID uploadId) {
    return repository.findById(uploadId).map(mapper::toDomain);
  }

  @Override
  public Optional<Username> findOwner(UUID uploadId) {
    return repository.findOwner(uploadId).map(Username::new);
  }

  @Override
  public Optional<AvatarUpload> findCurrent(Username owner) {
    return repository.findByUsernameAndStatus(owner.value(), "VALID").map(mapper::toDomain);
  }

  @Override
  public List<AvatarUpload> findUnconfirmed(Username owner) {
    return repository.findUnresolvedByOwner(owner.value()).stream().map(mapper::toDomain).toList();
  }

  @Override
  public List<UUID> findUnconfirmedDue(Instant now, int limit) {
    return repository.findUnconfirmedDue(now, PageRequest.of(0, limit));
  }
}
