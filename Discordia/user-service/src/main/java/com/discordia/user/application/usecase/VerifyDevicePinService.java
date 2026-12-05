package com.discordia.user.application.usecase;

import com.discordia.user.application.command.VerifyDevicePinCommand;
import com.discordia.user.application.port.in.VerifyDevicePinUseCase;
import com.discordia.user.application.port.out.DevicePinRepositoryPort;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.RecoveryTokenPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.VerifiedIdentity;
import com.discordia.user.domain.exception.DevicePinLockedException;
import com.discordia.user.domain.exception.InvalidCredentialsException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.DevicePin;
import com.discordia.user.domain.model.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VerifyDevicePinService implements VerifyDevicePinUseCase {
  private final UserRepositoryPort users;
  private final DevicePinRepositoryPort devicePins;
  private final PasswordHasher passwordHasher;
  private final RecoveryTokenPort secrets;
  private final Clock clock;
  private final int maxFailedAttempts;
  private final Duration lockDuration;

  public VerifyDevicePinService(
      UserRepositoryPort users,
      DevicePinRepositoryPort devicePins,
      PasswordHasher passwordHasher,
      RecoveryTokenPort secrets,
      Clock clock,
      @Value("${device-pin.max-failed-attempts:5}") int maxFailedAttempts,
      @Value("${device-pin.lock-duration:PT5M}") Duration lockDuration) {
    this.users = users;
    this.devicePins = devicePins;
    this.passwordHasher = passwordHasher;
    this.secrets = secrets;
    this.clock = clock;
    this.maxFailedAttempts = maxFailedAttempts;
    this.lockDuration = lockDuration;
  }

  /**
   * Un secreto desconocido o de otro dispositivo responde igual que un PIN incorrecto, para no
   * revelar qué parte falló. Los fallos se confirman aunque el método termine con excepción: si no,
   * el rollback borraría el contador y el bloqueo nunca llegaría.
   */
  @Override
  @Transactional(
      noRollbackFor = {InvalidCredentialsException.class, DevicePinLockedException.class})
  public VerifiedIdentity execute(VerifyDevicePinCommand command) {
    Instant now = clock.instant();
    DevicePin devicePin =
        devicePins
            .findByDeviceSecretHashForUpdate(secrets.hash(command.deviceSecret()))
            .filter(candidate -> candidate.deviceId().equals(command.deviceId()))
            .orElseThrow(() -> new InvalidCredentialsException("Invalid PIN"));

    if (devicePin.isLockedAt(now)) {
      throw new DevicePinLockedException(devicePin.lockedUntil());
    }

    User user =
        users
            .findByUsername(devicePin.username())
            .filter(
                candidate ->
                    candidate.deletedAt() == null
                        && candidate.accountStatus() == AccountStatus.ACTIVE)
            .orElseThrow(() -> new InvalidCredentialsException("Invalid PIN"));

    if (!passwordHasher.matches(command.pin(), devicePin.pinHash())) {
      DevicePin failed = devicePin.registerFailedAttempt(now, maxFailedAttempts, lockDuration);
      devicePins.save(failed);
      if (failed.isLockedAt(now)) {
        throw new DevicePinLockedException(failed.lockedUntil());
      }
      throw new InvalidCredentialsException("Invalid PIN");
    }

    if (devicePin.failedAttempts() > 0) {
      devicePins.save(devicePin.registerSuccessfulAttempt(now));
    }
    return new VerifiedIdentity(user.username(), user.platformRole());
  }
}
