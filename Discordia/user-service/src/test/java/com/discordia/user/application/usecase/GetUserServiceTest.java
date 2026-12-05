package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.MISSING;
import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.GetUserCommand;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GetUserServiceTest {

  private UserRepositoryPort userRepositoryPort;
  private GetUserService getUserService;

  @BeforeEach
  void setUp() {
    userRepositoryPort = mock(UserRepositoryPort.class);
    getUserService = new GetUserService(userRepositoryPort);
  }

  @Test
  void shouldReturnUserWhenExistsAndActive() {
    GetUserCommand command = new GetUserCommand(TEST_USER);
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User existingUser =
        new User("test@example.com", TEST_USER, "Password123", now, null, null, null, null);

    when(userRepositoryPort.findByUsername(command.username()))
        .thenReturn(Optional.of(existingUser));

    User result = getUserService.execute(command);

    assertNotNull(result);
    assertEquals(TEST_USER, result.username());
    assertEquals("test@example.com", result.email());
  }

  @Test
  void shouldThrowExceptionWhenUserDoesNotExist() {
    GetUserCommand command = new GetUserCommand(MISSING);

    when(userRepositoryPort.findByUsername(command.username())).thenReturn(Optional.empty());

    assertThrows(UserNotFoundException.class, () -> getUserService.execute(command));
  }

  @Test
  void shouldThrowExceptionWhenUserIsDeleted() {
    GetUserCommand command = new GetUserCommand(TEST_USER);
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User deletedUser =
        new User("test@example.com", TEST_USER, "Password123", now, null, null, now, OTHER_USER);

    when(userRepositoryPort.findByUsername(command.username()))
        .thenReturn(Optional.of(deletedUser));

    assertThrows(UserNotFoundException.class, () -> getUserService.execute(command));
  }
}
