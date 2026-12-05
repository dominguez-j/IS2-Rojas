package com.discordia.user.adapter.out.persistence.repository.twofactor;

import com.discordia.user.adapter.out.persistence.entity.twofactor.TwoFactorEntity;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TwoFactorRepositoryAdapter implements TwoFactorRepositoryPort {
  private final TwoFactorRepository repository;

  @Override
  public Optional<TwoFactor> findByUsername(Username username) {
    return repository.findById(username.value()).map(this::toDomain);
  }

  @Override
  public Optional<TwoFactor> findByUsernameForUpdate(Username username) {
    return repository.findForUpdate(username.value()).map(this::toDomain);
  }

  @Override
  public void save(TwoFactor twoFactor) {
    repository.save(toEntity(twoFactor));
  }

  @Override
  public void deleteByUsername(Username username) {
    repository.deleteById(username.value());
  }

  private TwoFactorEntity toEntity(TwoFactor twoFactor) {
    return new TwoFactorEntity(
        twoFactor.username().value(),
        twoFactor.secretCiphertext(),
        twoFactor.enabled(),
        twoFactor.lastUsedStep(),
        twoFactor.createdAt(),
        twoFactor.enabledAt(),
        twoFactor.updatedAt());
  }

  private TwoFactor toDomain(TwoFactorEntity entity) {
    return new TwoFactor(
        new Username(entity.getUsername()),
        entity.getSecretCiphertext(),
        entity.isEnabled(),
        entity.getLastUsedStep(),
        entity.getCreatedAt(),
        entity.getEnabledAt(),
        entity.getUpdatedAt());
  }
}
