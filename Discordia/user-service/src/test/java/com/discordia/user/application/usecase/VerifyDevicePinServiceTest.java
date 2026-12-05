package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.application.command.VerifyDevicePinCommand;
import com.discordia.user.application.port.out.DevicePinRepositoryPort;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.RecoveryTokenPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.VerifiedIdentity;
import com.discordia.user.domain.exception.DevicePinLockedException;
import com.discordia.user.domain.exception.InvalidCredentialsException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.DevicePin;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class VerifyDevicePinServiceTest {

  private static final Instant NOW = Instant.parse("2026-10-04T12:00:00Z");
  private static final Duration LOCK = Duration.ofMinutes(5);
  private static final String DEVICE_ID = "device-1234";

  private UserRepositoryPort users;
  private DevicePinRepositoryPort devicePins;
  private PasswordHasher passwordHasher;
  private VerifyDevicePinService service;

  @BeforeEach
  void setUp() {
    users = mock(UserRepositoryPort.class);
    devicePins = mock(DevicePinRepositoryPort.class);
    passwordHasher = mock(PasswordHasher.class);
    RecoveryTokenPort secrets = mock(RecoveryTokenPort.class);
    service =
        new VerifyDevicePinService(
            users, devicePins, passwordHasher, secrets, Clock.fixed(NOW, ZoneOffset.UTC), 5, LOCK);
    when(secrets.hash("raw-secret")).thenReturn("secret-hash");
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));
    when(passwordHasher.matches("482915", "pin-hash")).thenReturn(true);
  }

  @Test
  void shouldReturnIdentityWhenPinMatches() {
    stored(configured());

    VerifiedIdentity identity = service.execute(command(DEVICE_ID, "482915"));

    assertThat(identity.username()).isEqualTo(TEST_USER);
    verify(devicePins, never()).save(any());
  }

  @Test
  void shouldRejectUnknownDeviceSecret() {
    when(devicePins.findByDeviceSecretHashForUpdate("secret-hash")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(command(DEVICE_ID, "482915")))
        .isInstanceOf(InvalidCredentialsException.class);
  }

  @Test
  void shouldRejectPinFromAnotherDevice() {
    stored(configured());

    assertThatThrownBy(() -> service.execute(command("other-device", "482915")))
        .isInstanceOf(InvalidCredentialsException.class);
    verify(devicePins, never()).save(any());
  }

  @Test
  void shouldCountWrongPinAsFailedAttempt() {
    stored(configured());

    assertThatThrownBy(() -> service.execute(command(DEVICE_ID, "000000")))
        .isInstanceOf(InvalidCredentialsException.class);

    assertThat(captureSaved().failedAttempts()).isEqualTo(1);
  }

  @Test
  void shouldLockOnFifthWrongPin() {
    DevicePin almostLocked = configured();
    for (int attempt = 0; attempt < 4; attempt++) {
      almostLocked = almostLocked.registerFailedAttempt(NOW, 5, LOCK);
    }
    stored(almostLocked);

    assertThatThrownBy(() -> service.execute(command(DEVICE_ID, "000000")))
        .isInstanceOf(DevicePinLockedException.class)
        .satisfies(
            error ->
                assertThat(((DevicePinLockedException) error).lockedUntil())
                    .isEqualTo(NOW.plus(LOCK)));
    assertThat(captureSaved().isLockedAt(NOW)).isTrue();
  }

  @Test
  void shouldRejectEvenTheRightPinWhileLocked() {
    stored(configured().registerFailedAttempt(NOW, 1, LOCK));

    assertThatThrownBy(() -> service.execute(command(DEVICE_ID, "482915")))
        .isInstanceOf(DevicePinLockedException.class);
    verify(passwordHasher, never()).matches(any(), any());
  }

  @Test
  void shouldAllowPinAgainOnceTheLockExpires() {
    stored(configured().registerFailedAttempt(NOW.minus(LOCK), 1, LOCK));

    VerifiedIdentity identity = service.execute(command(DEVICE_ID, "482915"));

    assertThat(identity.username()).isEqualTo(TEST_USER);
  }

  @Test
  void shouldResetFailuresAfterSuccessfulPin() {
    stored(configured().registerFailedAttempt(NOW, 5, LOCK));

    service.execute(command(DEVICE_ID, "482915"));

    assertThat(captureSaved().failedAttempts()).isZero();
  }

  @Test
  void shouldRejectSuspendedAccounts() {
    stored(configured());
    when(users.findByUsername(TEST_USER)).thenReturn(Optional.of(user(AccountStatus.SUSPENDED)));

    assertThatThrownBy(() -> service.execute(command(DEVICE_ID, "482915")))
        .isInstanceOf(InvalidCredentialsException.class);
  }

  private void stored(DevicePin devicePin) {
    when(devicePins.findByDeviceSecretHashForUpdate("secret-hash"))
        .thenReturn(Optional.of(devicePin));
  }

  private DevicePin configured() {
    return DevicePin.configure(TEST_USER, DEVICE_ID, "pin-hash", "secret-hash", NOW);
  }

  private VerifyDevicePinCommand command(String deviceId, String pin) {
    return new VerifyDevicePinCommand(deviceId, "raw-secret", pin);
  }

  private DevicePin captureSaved() {
    ArgumentCaptor<DevicePin> captor = ArgumentCaptor.forClass(DevicePin.class);
    verify(devicePins).save(captor.capture());
    return captor.getValue();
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
