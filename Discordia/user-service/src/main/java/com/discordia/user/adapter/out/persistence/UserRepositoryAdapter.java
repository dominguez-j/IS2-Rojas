package com.discordia.user.adapter.out.persistence;

import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.AdminUserPage;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class UserRepositoryAdapter implements UserRepositoryPort {

  private final UserRepository repository;
  private final UserMapper mapper;
  private final EntityManager entityManager;

  @Override
  @Transactional
  public User create(User user) {
    UserEntity entity = mapper.toEntity(user);
    entityManager.persist(entity);
    entityManager.flush();
    return mapper.toDomain(entity);
  }

  @Override
  public User save(User user) {
    UserEntity entity = mapper.toEntity(user);
    UserEntity saved = repository.save(entity);
    return mapper.toDomain(saved);
  }

  @Override
  public Optional<User> findByEmail(String email) {
    return repository.findByEmailIgnoreCase(email).map(mapper::toDomain);
  }

  @Override
  public Optional<User> findByUsername(Username username) {
    return repository.findById(username.value()).map(mapper::toDomain);
  }

  @Override
  public List<User> findByUsernames(List<Username> usernames) {
    return repository
        .findByUsernameInAndDeletedAtIsNull(usernames.stream().map(Username::value).toList())
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public AdminUserPage searchActiveAccounts(
      String query, AccountStatus accountStatus, int page, int size) {
    String normalizedQuery = query == null || query.isBlank() ? "" : query.strip();
    var result =
        repository.searchForAdministration(
            normalizedQuery,
            accountStatus,
            PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "username")));
    return new AdminUserPage(
        result.getContent().stream().map(mapper::toDomain).toList(),
        result.getNumber(),
        result.getSize(),
        result.getTotalElements(),
        result.getTotalPages());
  }
}
