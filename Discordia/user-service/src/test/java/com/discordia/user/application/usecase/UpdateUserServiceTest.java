package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.MISSING;
import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.UpdateUserCommand;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.InvalidEmailException;
import com.discordia.user.domain.exception.UserAlreadyExistsException;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Email;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UpdateUserServiceTest {

  private UserRepositoryPort userRepositoryPort;
  private UpdateUserService updateUserService;

  @BeforeEach
  void setUp() {
    userRepositoryPort = mock(UserRepositoryPort.class);
    updateUserService = new UpdateUserService(userRepositoryPort);
  }

  @Test
  void shouldNormalizeEmailAndUpdateOnlyProvidedFields() {
    UpdateUserCommand command =
        new UpdateUserCommand(TEST_USER, "  NewUser@Example.com  ", null, OTHER_USER);
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User currentUser =
        new User("test@example.com", TEST_USER, "Password123", now, null, null, null, null);

    when(userRepositoryPort.findByUsername(command.username()))
        .thenReturn(Optional.of(currentUser));
    when(userRepositoryPort.findByEmail("newuser@example.com")).thenReturn(Optional.empty());
    when(userRepositoryPort.save(any(User.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    User result = updateUserService.execute(command);

    assertNotNull(result);
    assertEquals("newuser@example.com", result.email());
    assertEquals(TEST_USER, result.username());
    assertEquals("Password123", result.password());
    assertEquals(now, result.createdAt());
    assertNotNull(result.updatedAt());
    assertEquals(OTHER_USER, result.updatedBy());
    verify(userRepositoryPort, times(1)).save(any(User.class));
    verify(userRepositoryPort).findByEmail("newuser@example.com");
    verify(userRepositoryPort).findByUsername(TEST_USER);
  }

  @Test
  void shouldRejectEmailLongerThanMaxLengthWithoutSaving() {
    String tooLong = "a".repeat(Email.MAX_LENGTH - "@example.com".length() + 1) + "@example.com";
    UpdateUserCommand command = new UpdateUserCommand(TEST_USER, tooLong, null, OTHER_USER);
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User currentUser =
        new User("test@example.com", TEST_USER, "Password123", now, null, null, null, null);

    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.of(currentUser));

    assertThrows(InvalidEmailException.class, () -> updateUserService.execute(command));
    verify(userRepositoryPort, never()).save(any(User.class));
  }

  @Test
  void shouldThrowExceptionWhenUserDoesNotExist() {
    UpdateUserCommand command = new UpdateUserCommand(MISSING, null, null, OTHER_USER);

    when(userRepositoryPort.findByUsername(command.username())).thenReturn(Optional.empty());

    assertThrows(UserNotFoundException.class, () -> updateUserService.execute(command));
    verify(userRepositoryPort, never()).save(any(User.class));
  }

  @Test
  void shouldThrowExceptionWhenUserIsDeleted() {
    UpdateUserCommand command = new UpdateUserCommand(TEST_USER, null, null, OTHER_USER);
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User deletedUser =
        new User("test@example.com", TEST_USER, "Password123", now, null, null, now, OTHER_USER);

    when(userRepositoryPort.findByUsername(command.username()))
        .thenReturn(Optional.of(deletedUser));

    assertThrows(UserNotFoundException.class, () -> updateUserService.execute(command));
    verify(userRepositoryPort, never()).save(any(User.class));
  }

  @Test
  void shouldThrowExceptionWhenEmailBelongsToAnotherActiveUser() {
    UpdateUserCommand command =
        new UpdateUserCommand(TEST_USER, "other@example.com", null, OTHER_USER);
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User currentUser =
        new User("test@example.com", TEST_USER, "Password123", now, null, null, null, null);
    User otherUser =
        new User("other@example.com", OTHER_USER, "Password123", now, null, null, null, null);

    when(userRepositoryPort.findByUsername(command.username()))
        .thenReturn(Optional.of(currentUser));
    when(userRepositoryPort.findByEmail(command.email())).thenReturn(Optional.of(otherUser));

    assertThrows(UserAlreadyExistsException.class, () -> updateUserService.execute(command));
    verify(userRepositoryPort, never()).save(any(User.class));
  }

  @Test
  void shouldPassWhenEmailBelongsToSameUser() {
    UpdateUserCommand command =
        new UpdateUserCommand(TEST_USER, "test@example.com", null, OTHER_USER);
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User currentUser =
        new User("test@example.com", TEST_USER, "Password123", now, null, null, null, null);

    when(userRepositoryPort.findByUsername(command.username()))
        .thenReturn(Optional.of(currentUser));
    when(userRepositoryPort.findByEmail(command.email())).thenReturn(Optional.of(currentUser));
    when(userRepositoryPort.save(any(User.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    User result = updateUserService.execute(command);

    assertNotNull(result);
    assertEquals("test@example.com", result.email());
    verify(userRepositoryPort, times(1)).save(any(User.class));
  }
}
