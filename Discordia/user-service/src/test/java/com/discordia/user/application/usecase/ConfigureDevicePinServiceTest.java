package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.application.command.ConfigureDevicePinCommand;
import com.discordia.user.application.command.VerifyTwoFactorCommand;
import com.discordia.user.application.port.in.VerifyTwoFactorUseCase;
import com.discordia.user.application.port.out.DevicePinRepositoryPort;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.RecoveryTokenPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.DevicePinRegistration;
import com.discordia.user.domain.exception.InvalidPinException;
import com.discordia.user.domain.exception.InvalidTwoFactorCodeException;
import com.discordia.user.domain.exception.PasswordMismatchException;
import com.discordia.user.domain.exception.PinRequiresPasswordException;
import com.discordia.user.domain.exception.TwoFactorCodeRequiredException;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.DevicePin;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ConfigureDevicePinServiceTest {

  private static final Instant NOW = Instant.parse("2026-10-04T12:00:00Z");
  private static final String PASSWORD = "Password123";

  private UserRepositoryPort users;
  private DevicePinRepositoryPort devicePins;
  private PasswordHasher passwordHasher;
  private RecoveryTokenPort secrets;
  private TwoFactorRepositoryPort twoFactors;
  private VerifyTwoFactorUseCase verifyTwoFactor;
  private ConfigureDevicePinService service;

  @BeforeEach
  void setUp() {
    users = mock(UserRepositoryPort.class);
    devicePins = mock(DevicePinRepositoryPort.class);
    passwordHasher = mock(PasswordHasher.class);
    secrets = mock(RecoveryTokenPort.class);
    twoFactors = mock(TwoFactorRepositoryPort.class);
    verifyTwoFactor = mock(VerifyTwoFactorUseCase.class);
    service =
        new ConfigureDevicePinService(
            users,
            devicePins,
            passwordHasher,
            secrets,
            twoFactors,
            verifyTwoFactor,
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(passwordHasher.hash("482915")).thenReturn("pin-hash");
    when(secrets.generate()).thenReturn("raw-secret");
    when(secrets.hash("raw-secret")).thenReturn("secret-hash");
    when(passwordHasher.matches(PASSWORD, "password-hash")).thenReturn(true);
    when(twoFactors.findByUsername(TEST_USER)).thenReturn(Optional.empty());
  }

  @Test
  void shouldStoreHashedPinAndReturnDeviceSecret() {
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));
    when(devicePins.findByUsernameAndDeviceId(TEST_USER, "device-1234"))
        .thenReturn(Optional.empty());

    DevicePinRegistration registration = service.execute(command("482915", PASSWORD, null));

    assertThat(registration.deviceSecret()).isEqualTo("raw-secret");
    DevicePin saved = captureSaved();
    assertThat(saved.username()).isEqualTo(TEST_USER);
    assertThat(saved.deviceId()).isEqualTo("device-1234");
    assertThat(saved.pinHash()).isEqualTo("pin-hash");
    assertThat(saved.deviceSecretHash()).isEqualTo("secret-hash");
  }

  @Test
  void shouldReplaceExistingPinOfTheSameDevice() {
    DevicePin existing =
        DevicePin.configure(TEST_USER, "device-1234", "old-hash", "old-secret", NOW)
            .registerFailedAttempt(NOW, 1, Duration.ofMinutes(5));
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));
    when(devicePins.findByUsernameAndDeviceId(TEST_USER, "device-1234"))
        .thenReturn(Optional.of(existing));

    service.execute(command("482915", PASSWORD, null));

    DevicePin saved = captureSaved();
    assertThat(saved.pinId()).isEqualTo(existing.pinId());
    assertThat(saved.pinHash()).isEqualTo("pin-hash");
    assertThat(saved.isLockedAt(NOW)).isFalse();
  }

  @Test
  void shouldRejectInvalidPinBeforeTouchingStorage() {
    assertThatThrownBy(() -> service.execute(command("123", PASSWORD, null)))
        .isInstanceOf(InvalidPinException.class);

    verify(devicePins, never()).save(any());
  }

  @Test
  void shouldRejectSuspendedAccounts() {
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.SUSPENDED)));

    assertThatThrownBy(() -> service.execute(command("482915", PASSWORD, null)))
        .isInstanceOf(UserNotFoundException.class);

    verify(devicePins, never()).save(any());
  }

  @Test
  void shouldRejectAWrongPassword() {
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));

    assertThatThrownBy(() -> service.execute(command("482915", "WrongPassword1", null)))
        .isInstanceOf(PasswordMismatchException.class);

    verify(devicePins, never()).save(any());
  }

  @Test
  void shouldRejectAccountsWithoutPassword() {
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(userWithPassword(null)));

    assertThatThrownBy(() -> service.execute(command("482915", PASSWORD, null)))
        .isInstanceOf(PinRequiresPasswordException.class);

    verify(devicePins, never()).save(any());
  }

  @Test
  void shouldAskForTheCodeWhenTheAccountHasTwoFactor() {
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));
    when(twoFactors.findByUsername(TEST_USER)).thenReturn(Optional.of(enabledTwoFactor()));

    assertThatThrownBy(() -> service.execute(command("482915", PASSWORD, " ")))
        .isInstanceOf(TwoFactorCodeRequiredException.class);

    verify(devicePins, never()).save(any());
  }

  @Test
  void shouldRejectAWrongTwoFactorCode() {
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));
    when(twoFactors.findByUsername(TEST_USER)).thenReturn(Optional.of(enabledTwoFactor()));
    when(verifyTwoFactor.execute(new VerifyTwoFactorCommand(TEST_USER, "000000")))
        .thenThrow(new InvalidTwoFactorCodeException());

    assertThatThrownBy(() -> service.execute(command("482915", PASSWORD, "000000")))
        .isInstanceOf(InvalidTwoFactorCodeException.class);

    verify(devicePins, never()).save(any());
  }

  @Test
  void shouldNotSpendTheCodeWhenThePasswordIsWrong() {
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));
    when(twoFactors.findByUsername(TEST_USER)).thenReturn(Optional.of(enabledTwoFactor()));

    assertThatThrownBy(() -> service.execute(command("482915", "WrongPassword1", "123456")))
        .isInstanceOf(PasswordMismatchException.class);

    verify(verifyTwoFactor, never()).execute(any());
  }

  @Test
  void shouldConfigureWithPasswordAndTwoFactorCode() {
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));
    when(twoFactors.findByUsername(TEST_USER)).thenReturn(Optional.of(enabledTwoFactor()));
    when(devicePins.findByUsernameAndDeviceId(TEST_USER, "device-1234"))
        .thenReturn(Optional.empty());

    service.execute(command("482915", PASSWORD, "123456"));

    verify(verifyTwoFactor).execute(new VerifyTwoFactorCommand(TEST_USER, "123456"));
    assertThat(captureSaved().pinHash()).isEqualTo("pin-hash");
  }

  private ConfigureDevicePinCommand command(String pin, String password, String twoFactorCode) {
    return new ConfigureDevicePinCommand(TEST_USER, "device-1234", pin, password, twoFactorCode);
  }

  private TwoFactor enabledTwoFactor() {
    return TwoFactor.pending(TEST_USER, "cipher", NOW).enable(1L, NOW);
  }

  private DevicePin captureSaved() {
    ArgumentCaptor<DevicePin> captor = ArgumentCaptor.forClass(DevicePin.class);
    verify(devicePins).save(captor.capture());
    return captor.getValue();
  }

  private User userWithPassword(String passwordHash) {
    return new User(
        "test@example.com",
        TEST_USER,
        passwordHash,
        AccountStatus.ACTIVE,
        PlatformRole.USER,
        NOW,
        null,
        null,
        null,
        null);
  }

  private User user(AccountStatus status) {
    return new User(
        "test@example.com",
        TEST_USER,
        "password-hash",
        status,
        PlatformRole.USER,
        NOW,
        null,
        null,
        null,
        null);
  }
}
