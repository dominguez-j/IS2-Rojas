package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.CreateUserCommand;
import com.discordia.user.application.command.createprofile.CreateUserProfileCommandHandlerImpl;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.UserAlreadyExistsException;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CreateUserServiceTest {

  private UserRepositoryPort userRepositoryPort;
  private PasswordHasher passwordHasher;
  private UserProfileRepositoryPort profileRepositoryPort;
  private CreateUserService createUserService;

  @BeforeEach
  void setUp() {
    userRepositoryPort = mock(UserRepositoryPort.class);
    passwordHasher = mock(PasswordHasher.class);
    profileRepositoryPort = mock(UserProfileRepositoryPort.class);
    when(passwordHasher.hash(anyString())).thenReturn("hashed-password");
    createUserService =
        new CreateUserService(
            userRepositoryPort,
            passwordHasher,
            new CreateUserProfileCommandHandlerImpl(profileRepositoryPort));
  }

  @Test
  void shouldCreateNewUserWithNormalizedIdentityWhenNotExists() {
    CreateUserCommand command =
        new CreateUserCommand("  Owner@Example.COM ", "  TestUser  ", "Password123");

    when(userRepositoryPort.findByEmail("owner@example.com")).thenReturn(Optional.empty());
    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.empty());
    when(userRepositoryPort.create(any(User.class)))
        .thenAnswer(
            invocation -> {
              User unsaved = invocation.getArgument(0);
              assertEquals(TEST_USER, unsaved.username());
              return unsaved;
            });

    User result = createUserService.execute(command);

    assertNotNull(result);
    assertEquals("owner@example.com", result.email());
    assertEquals(TEST_USER, result.username());
    assertEquals("hashed-password", result.password());
    verify(userRepositoryPort, times(1)).create(any(User.class));
    verify(userRepositoryPort, never()).save(any(User.class));
    verify(profileRepositoryPort).saveProfile(any());
    verify(passwordHasher, times(1)).hash("Password123");
    verify(userRepositoryPort).findByEmail("owner@example.com");
    verify(userRepositoryPort).findByUsername(TEST_USER);
  }

  @Test
  void shouldThrowExceptionWhenEmailAlreadyExistsAndActive() {
    CreateUserCommand command =
        new CreateUserCommand("test@example.com", "testuser", "Password123");
    User existingUser =
        new User(
            "test@example.com", OTHER_USER, "Password123", Instant.now(), null, null, null, null);

    when(userRepositoryPort.findByEmail(command.email())).thenReturn(Optional.of(existingUser));

    assertThrows(UserAlreadyExistsException.class, () -> createUserService.execute(command));
    verify(userRepositoryPort, never()).save(any(User.class));
  }

  @Test
  void shouldReactivateUserWhenEmailExistsButDeleted() {
    CreateUserCommand command =
        new CreateUserCommand("test@example.com", "testuser", "Password123");
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User deletedUser =
        new User("test@example.com", TEST_USER, "Password123", now, null, null, now, OTHER_USER);

    when(userRepositoryPort.findByEmail(command.email())).thenReturn(Optional.of(deletedUser));
    when(userRepositoryPort.save(any(User.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    User result = createUserService.execute(command);

    assertNotNull(result);
    assertEquals(TEST_USER, result.username());
    assertEquals("hashed-password", result.password());
    assertNull(result.deletedAt());
    assertNull(result.deletedBy());
    verify(userRepositoryPort, times(1)).save(any(User.class));
    verify(userRepositoryPort, never()).create(any(User.class));
  }

  @Test
  void shouldThrowExceptionWhenUsernameAlreadyExistsAndActive() {
    CreateUserCommand command = new CreateUserCommand("new@example.com", "testuser", "Password123");
    User existingUser =
        new User(
            "other@example.com", TEST_USER, "Password123", Instant.now(), null, null, null, null);

    when(userRepositoryPort.findByEmail(command.email())).thenReturn(Optional.empty());
    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.of(existingUser));

    assertThrows(UserAlreadyExistsException.class, () -> createUserService.execute(command));
    verify(userRepositoryPort, never()).save(any(User.class));
  }

  @Test
  void shouldReactivateUserWhenUsernameExistsButDeleted() {
    CreateUserCommand command = new CreateUserCommand("new@example.com", "testuser", "Password123");
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User deletedUser =
        new User("old@example.com", TEST_USER, "Password123", now, null, null, now, OTHER_USER);

    when(userRepositoryPort.findByEmail(command.email())).thenReturn(Optional.empty());
    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.of(deletedUser));
    when(userRepositoryPort.save(any(User.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    User result = createUserService.execute(command);

    assertNotNull(result);
    assertEquals(TEST_USER, result.username());
    assertEquals("hashed-password", result.password());
    assertNull(result.deletedAt());
    assertNull(result.deletedBy());
    verify(userRepositoryPort, times(1)).save(any(User.class));
    verify(userRepositoryPort, never()).create(any(User.class));
  }
}
