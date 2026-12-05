package com.discordia.user.adapter.out.persistence.block;

import com.discordia.user.application.port.out.UserBlockRepositoryPort;
import com.discordia.user.domain.model.UserBlock;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class UserBlockRepositoryAdapter implements UserBlockRepositoryPort {
  private final UserBlockRepository repository;

  @Override
  public boolean existsEitherDirection(Username first, Username second) {
    return repository.existsEitherDirection(first.value(), second.value());
  }

  @Override
  public boolean exists(Username blocker, Username blocked) {
    return repository.existsById(new UserBlockId(blocker.value(), blocked.value()));
  }

  @Override
  public List<UserBlock> findByBlocker(Username blocker) {
    return repository.findByIdBlockerUsernameOrderByCreatedAtAsc(blocker.value()).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public UserBlock save(UserBlock block) {
    return toDomain(
        repository.save(
            new UserBlockEntity(
                new UserBlockId(block.blocker().value(), block.blocked().value()),
                block.createdAt())));
  }

  @Override
  @Transactional
  public void delete(Username blocker, Username blocked) {
    repository.deletePair(blocker.value(), blocked.value());
  }

  private UserBlock toDomain(UserBlockEntity entity) {
    return new UserBlock(
        new Username(entity.getId().getBlockerUsername()),
        new Username(entity.getId().getBlockedUsername()),
        entity.getCreatedAt());
  }
}
