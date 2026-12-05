package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.VerifyIdentityCommand;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.VerifiedIdentity;
import com.discordia.user.domain.exception.InvalidCredentialsException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VerifyIdentityServiceTest {

  private UserRepositoryPort userRepositoryPort;
  private PasswordHasher passwordHasher;
  private TwoFactorRepositoryPort twoFactors;
  private VerifyIdentityService verifyIdentityService;

  @BeforeEach
  void setUp() {
    userRepositoryPort = mock(UserRepositoryPort.class);
    passwordHasher = mock(PasswordHasher.class);
    twoFactors = mock(TwoFactorRepositoryPort.class);
    when(twoFactors.findByUsername(any())).thenReturn(Optional.empty());
    verifyIdentityService =
        new VerifyIdentityService(userRepositoryPort, passwordHasher, twoFactors);
  }

  @Test
  void shouldNormalizeIdentifierBeforeLookup() {
    VerifyIdentityCommand command =
        new VerifyIdentityCommand("  Test@Example.com  ", "Password123");
    User user = activeUser("test@example.com", TEST_USER, "hashed-password");

    when(userRepositoryPort.findByEmail("test@example.com")).thenReturn(Optional.of(user));
    when(passwordHasher.matches(command.password(), user.password())).thenReturn(true);

    VerifiedIdentity result = verifyIdentityService.execute(command);

    assertEquals(TEST_USER, result.username());
    verify(userRepositoryPort).findByEmail("test@example.com");
    verify(userRepositoryPort, never()).findByUsername(any());
    verify(passwordHasher, times(1)).matches("Password123", "hashed-password");
  }

  @Test
  void shouldResolveIdentifierByUsernameWhenEmailNotFound() {
    VerifyIdentityCommand command = new VerifyIdentityCommand("testuser", "Password123");
    User user = activeUser("test@example.com", TEST_USER, "hashed-password");

    when(userRepositoryPort.findByEmail(command.identifier())).thenReturn(Optional.empty());
    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.of(user));
    when(passwordHasher.matches(command.password(), user.password())).thenReturn(true);

    VerifiedIdentity result = verifyIdentityService.execute(command);

    assertEquals(TEST_USER, result.username());
  }

  @Test
  void shouldThrowExceptionWhenIdentifierIsNotFound() {
    VerifyIdentityCommand command = new VerifyIdentityCommand("unknown@example.com", "Password123");

    when(userRepositoryPort.findByEmail(command.identifier())).thenReturn(Optional.empty());
    // The email-shaped identifier is not a valid Username, so no username lookup is made.

    assertThrows(InvalidCredentialsException.class, () -> verifyIdentityService.execute(command));
  }

  @Test
  void shouldThrowExceptionWhenAccountIsDeleted() {
    VerifyIdentityCommand command = new VerifyIdentityCommand("test@example.com", "Password123");
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    User deletedUser =
        new User(
            "test@example.com", TEST_USER, "hashed-password", now, null, null, now, OTHER_USER);

    when(userRepositoryPort.findByEmail(command.identifier())).thenReturn(Optional.of(deletedUser));

    assertThrows(InvalidCredentialsException.class, () -> verifyIdentityService.execute(command));
    verify(passwordHasher, never()).matches(anyString(), anyString());
  }

  @Test
  void shouldThrowExceptionWhenPasswordDoesNotMatch() {
    VerifyIdentityCommand command = new VerifyIdentityCommand("test@example.com", "WrongPass123");
    User user = activeUser("test@example.com", TEST_USER, "hashed-password");

    when(userRepositoryPort.findByEmail(command.identifier())).thenReturn(Optional.of(user));
    when(passwordHasher.matches(command.password(), user.password())).thenReturn(false);

    assertThrows(InvalidCredentialsException.class, () -> verifyIdentityService.execute(command));
    verify(passwordHasher, times(1)).matches("WrongPass123", "hashed-password");
  }

  @Test
  void shouldRejectPasswordLoginForFederatedAccountWithoutPassword() {
    VerifyIdentityCommand command = new VerifyIdentityCommand("test@example.com", "Password123");
    when(userRepositoryPort.findByEmail(command.identifier()))
        .thenReturn(Optional.of(activeUser("test@example.com", TEST_USER, null)));

    assertThrows(InvalidCredentialsException.class, () -> verifyIdentityService.execute(command));
    verifyNoInteractions(passwordHasher);
  }

  @Test
  void shouldRejectSuspendedAccountBeforeCheckingPassword() {
    VerifyIdentityCommand command = new VerifyIdentityCommand("test@example.com", "Password123");
    User suspended =
        new User(
            "test@example.com",
            TEST_USER,
            "hashed-password",
            AccountStatus.SUSPENDED,
            PlatformRole.USER,
            Instant.now(),
            null,
            null,
            null,
            null);
    when(userRepositoryPort.findByEmail(command.identifier())).thenReturn(Optional.of(suspended));

    assertThrows(InvalidCredentialsException.class, () -> verifyIdentityService.execute(command));
    verifyNoInteractions(passwordHasher);
  }

  private User activeUser(
      String email,
      com.discordia.user.domain.model.valueObject.Username username,
      String password) {
    return new User(
        email,
        username,
        password,
        Instant.now().truncatedTo(ChronoUnit.MICROS),
        null,
        null,
        null,
        null);
  }

  @Test
  void shouldRequireSecondFactorWhenTwoFactorIsEnabled() {
    VerifyIdentityCommand command = new VerifyIdentityCommand("testuser", "Password123");
    User user = activeUser("test@example.com", TEST_USER, "hashed-password");
    Instant now = Instant.now();
    when(userRepositoryPort.findByEmail("testuser")).thenReturn(Optional.empty());
    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.of(user));
    when(passwordHasher.matches("Password123", "hashed-password")).thenReturn(true);
    when(twoFactors.findByUsername(TEST_USER))
        .thenReturn(Optional.of(TwoFactor.pending(TEST_USER, "cipher", now).enable(1L, now)));

    assertTrue(verifyIdentityService.execute(command).twoFactorRequired());
  }

  @Test
  void shouldNotRequireSecondFactorWhileSetupIsPending() {
    VerifyIdentityCommand command = new VerifyIdentityCommand("testuser", "Password123");
    User user = activeUser("test@example.com", TEST_USER, "hashed-password");
    when(userRepositoryPort.findByEmail("testuser")).thenReturn(Optional.empty());
    when(userRepositoryPort.findByUsername(TEST_USER)).thenReturn(Optional.of(user));
    when(passwordHasher.matches("Password123", "hashed-password")).thenReturn(true);
    when(twoFactors.findByUsername(TEST_USER))
        .thenReturn(Optional.of(TwoFactor.pending(TEST_USER, "cipher", Instant.now())));

    assertFalse(verifyIdentityService.execute(command).twoFactorRequired());
  }
}
