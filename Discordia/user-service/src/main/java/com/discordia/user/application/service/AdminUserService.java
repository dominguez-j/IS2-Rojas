package com.discordia.user.application.service;

import com.discordia.user.application.port.out.IntegrationEventPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.AdminUserPage;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminUserService {
  private final UserRepositoryPort users;
  private final IntegrationEventPort events;
  private final Clock clock;

  @Transactional(readOnly = true)
  public AdminUserPage search(String query, AccountStatus accountStatus, int page, int size) {
    return users.searchActiveAccounts(query, accountStatus, page, size);
  }

  @Transactional(readOnly = true)
  public User find(String username) {
    return users
        .findByUsername(new Username(username))
        .filter(user -> user.deletedAt() == null)
        .orElseThrow(() -> new UserNotFoundException("User not found"));
  }

  @Transactional
  public User suspend(String username, String staffUsername) {
    return changeStatus(username, staffUsername, AccountStatus.SUSPENDED);
  }

  @Transactional
  public User reactivate(String username, String staffUsername) {
    return changeStatus(username, staffUsername, AccountStatus.ACTIVE);
  }

  private User changeStatus(String username, String staffUsername, AccountStatus targetStatus) {
    Username target = new Username(username);
    User current =
        users
            .findByUsername(target)
            .filter(user -> user.deletedAt() == null)
            .orElseThrow(() -> new UserNotFoundException("User not found"));
    if (current.accountStatus() == targetStatus) {
      return current;
    }

    Instant now = clock.instant();
    User updated =
        new User(
            current.email(),
            current.username(),
            current.password(),
            targetStatus,
            current.platformRole(),
            current.createdAt(),
            now,
            new Username(staffUsername),
            current.deletedAt(),
            current.deletedBy());
    User saved = users.save(updated);
    if (targetStatus == AccountStatus.SUSPENDED) {
      events.enqueueAccountSuspended(saved.username(), now);
    }
    return saved;
  }
}
