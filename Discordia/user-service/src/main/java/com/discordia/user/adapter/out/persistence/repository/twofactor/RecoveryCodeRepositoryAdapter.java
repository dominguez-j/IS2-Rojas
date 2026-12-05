package com.discordia.user.adapter.out.persistence.repository.twofactor;

import com.discordia.user.adapter.out.persistence.entity.twofactor.RecoveryCodeEntity;
import com.discordia.user.domain.model.RecoveryCode;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.RecoveryCodeRepositoryPort;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RecoveryCodeRepositoryAdapter implements RecoveryCodeRepositoryPort {
  private final RecoveryCodeRepository repository;

  @Override
  public List<RecoveryCode> findUnusedByUsername(Username username) {
    return repository.findByUsernameAndUsedAtIsNull(username.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public void replaceAll(Username username, List<RecoveryCode> codes) {
    repository.deleteAllByUsername(username.value());
    repository.saveAll(codes.stream().map(this::toEntity).toList());
  }

  @Override
  public void save(RecoveryCode code) {
    repository.save(toEntity(code));
  }

  @Override
  public void deleteByUsername(Username username) {
    repository.deleteAllByUsername(username.value());
  }

  private RecoveryCodeEntity toEntity(RecoveryCode code) {
    return new RecoveryCodeEntity(
        code.codeId(), code.username().value(), code.codeHash(), code.createdAt(), code.usedAt());
  }

  private RecoveryCode toDomain(RecoveryCodeEntity entity) {
    return new RecoveryCode(
        entity.getCodeId(),
        new Username(entity.getUsername()),
        entity.getCodeHash(),
        entity.getCreatedAt(),
        entity.getUsedAt());
  }
}
