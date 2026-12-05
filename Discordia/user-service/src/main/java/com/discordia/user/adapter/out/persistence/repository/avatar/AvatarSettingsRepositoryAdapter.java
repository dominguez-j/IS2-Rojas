package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.mapper.avatar.AvatarSettingsMapper;
import com.discordia.user.domain.model.AvatarSettings;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.AvatarSettingsRepositoryPort;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class AvatarSettingsRepositoryAdapter implements AvatarSettingsRepositoryPort {
  private final AvatarSettingsRepository repository;
  private final AvatarSettingsMapper mapper;

  @Override
  public Optional<AvatarSettings> findByOwner(Username owner) {
    return repository.findById(owner.value()).map(mapper::toDomain);
  }

  @Override
  public void save(AvatarSettings settings) {
    repository.saveAndFlush(mapper.toEntity(settings));
  }
}
