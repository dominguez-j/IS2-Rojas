package com.discordia.user.domain.model;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class DevicePinTest {

  private static final Instant NOW = Instant.parse("2026-10-04T12:00:00Z");
  private static final Duration LOCK = Duration.ofMinutes(5);

  @Test
  void shouldStartWithoutFailuresNorLock() {
    DevicePin pin = configured();

    assertThat(pin.failedAttempts()).isZero();
    assertThat(pin.isLockedAt(NOW)).isFalse();
  }

  @Test
  void shouldCountFailuresBelowTheLimit() {
    DevicePin pin = configured().registerFailedAttempt(NOW, 5, LOCK);

    assertThat(pin.failedAttempts()).isEqualTo(1);
    assertThat(pin.isLockedAt(NOW)).isFalse();
  }

  @Test
  void shouldLockForTheConfiguredDurationOnTheLastAllowedFailure() {
    DevicePin pin = configured();
    for (int attempt = 0; attempt < 5; attempt++) {
      pin = pin.registerFailedAttempt(NOW, 5, LOCK);
    }

    assertThat(pin.isLockedAt(NOW)).isTrue();
    assertThat(pin.isLockedAt(NOW.plus(LOCK).minusSeconds(1))).isTrue();
    assertThat(pin.isLockedAt(NOW.plus(LOCK))).isFalse();
    assertThat(pin.failedAttempts()).isZero();
  }

  @Test
  void shouldResetFailuresAfterSuccessfulAttempt() {
    DevicePin pin = configured().registerFailedAttempt(NOW, 5, LOCK).registerSuccessfulAttempt(NOW);

    assertThat(pin.failedAttempts()).isZero();
  }

  @Test
  void shouldKeepIdentityAndClearLockWhenReconfigured() {
    DevicePin locked = configured().registerFailedAttempt(NOW, 1, LOCK);

    DevicePin reconfigured = locked.reconfigure("new-pin-hash", "new-secret-hash", NOW);

    assertThat(reconfigured.pinId()).isEqualTo(locked.pinId());
    assertThat(reconfigured.pinHash()).isEqualTo("new-pin-hash");
    assertThat(reconfigured.deviceSecretHash()).isEqualTo("new-secret-hash");
    assertThat(reconfigured.isLockedAt(NOW)).isFalse();
  }

  @Test
  void shouldRejectBlankDeviceId() {
    assertThatThrownBy(() -> DevicePin.configure(TEST_USER, " ", "pin-hash", "secret-hash", NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private DevicePin configured() {
    return DevicePin.configure(TEST_USER, "device-1234", "pin-hash", "secret-hash", NOW);
  }
}
