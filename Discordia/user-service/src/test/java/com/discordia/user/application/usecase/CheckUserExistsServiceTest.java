package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CheckUserExistsServiceTest {

  private UserRepositoryPort userRepositoryPort;
  private CheckUserExistsService service;

  @BeforeEach
  void setUp() {
    userRepositoryPort = mock(UserRepositoryPort.class);
    service = new CheckUserExistsService(userRepositoryPort);
  }

  @Test
  void shouldReturnTrueForAnActiveUser() {
    when(userRepositoryPort.findByUsername(TEST_USER))
        .thenReturn(Optional.of(user(AccountStatus.ACTIVE, null)));

    assertTrue(service.execute("TESTUSER"));
  }

  @Test
  void shouldReturnFalseForAMissingUser() {
    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.empty());

    assertFalse(service.execute("testuser"));
  }

  @Test
  void shouldReturnFalseForADeletedUser() {
    when(userRepositoryPort.findByUsername(TEST_USER))
        .thenReturn(Optional.of(user(AccountStatus.ACTIVE, Instant.now())));

    assertFalse(service.execute("testuser"));
  }

  @Test
  void shouldReturnFalseForASuspendedUser() {
    when(userRepositoryPort.findByUsername(TEST_USER))
        .thenReturn(Optional.of(user(AccountStatus.SUSPENDED, null)));

    assertFalse(service.execute("testuser"));
  }

  private User user(AccountStatus status, Instant deletedAt) {
    return new User(
        "test@example.com",
        TEST_USER,
        "Password123",
        status,
        PlatformRole.USER,
        Instant.now(),
        null,
        null,
        deletedAt,
        null);
  }
}
