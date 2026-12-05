package com.discordia.user.adapter.out.persistence.recovery;

import com.discordia.user.application.port.out.PasswordRecoveryRepositoryPort;
import com.discordia.user.domain.model.PasswordRecovery;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PasswordRecoveryRepositoryAdapter implements PasswordRecoveryRepositoryPort {
  private final PasswordRecoveryRepository repository;

  @Override
  public PasswordRecovery save(PasswordRecovery recovery) {
    return toDomain(repository.save(toEntity(recovery)));
  }

  @Override
  public Optional<PasswordRecovery> findByTokenHashForUpdate(String tokenHash) {
    return repository.findByTokenHash(tokenHash).map(this::toDomain);
  }

  @Override
  public long countCreatedSince(Username username, Instant since) {
    return repository.countByUsernameAndCreatedAtGreaterThanEqual(username.value(), since);
  }

  @Override
  public void invalidateActiveForUser(Username username, Instant usedAt) {
    repository.invalidateActiveForUser(username.value(), usedAt);
  }

  private PasswordRecoveryEntity toEntity(PasswordRecovery recovery) {
    return new PasswordRecoveryEntity(
        recovery.recoveryId(),
        recovery.username().value(),
        recovery.tokenHash(),
        recovery.createdAt(),
        recovery.expiresAt(),
        recovery.usedAt());
  }

  private PasswordRecovery toDomain(PasswordRecoveryEntity entity) {
    return new PasswordRecovery(
        entity.getRecoveryId(),
        new Username(entity.getUsername()),
        entity.getTokenHash(),
        entity.getCreatedAt(),
        entity.getExpiresAt(),
        entity.getUsedAt());
  }
}
