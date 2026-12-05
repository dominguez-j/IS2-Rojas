package com.discordia.user.domain.model;

import com.discordia.user.domain.model.valueObject.Username;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Acceso por PIN de una cuenta en un dispositivo. El PIN y el secreto del dispositivo se guardan
 * hasheados: el secreto solo lo conoce el dispositivo que configuró el PIN, por eso otro
 * dispositivo no puede usarlo aunque conozca el PIN.
 */
public record DevicePin(
    UUID pinId,
    Username username,
    String deviceId,
    String pinHash,
    String deviceSecretHash,
    int failedAttempts,
    Instant lockedUntil,
    Instant createdAt,
    Instant updatedAt) {

  public DevicePin {
    Objects.requireNonNull(pinId, "pinId cannot be null");
    Objects.requireNonNull(username, "username cannot be null");
    Objects.requireNonNull(createdAt, "createdAt cannot be null");
    if (deviceId == null || deviceId.isBlank()) {
      throw new IllegalArgumentException("deviceId must not be blank");
    }
    if (pinHash == null || pinHash.isBlank()) {
      throw new IllegalArgumentException("pinHash must not be blank");
    }
    if (deviceSecretHash == null || deviceSecretHash.isBlank()) {
      throw new IllegalArgumentException("deviceSecretHash must not be blank");
    }
    if (failedAttempts < 0) {
      throw new IllegalArgumentException("failedAttempts cannot be negative");
    }
  }

  public static DevicePin configure(
      Username username, String deviceId, String pinHash, String deviceSecretHash, Instant now) {
    return new DevicePin(
        UUID.randomUUID(), username, deviceId, pinHash, deviceSecretHash, 0, null, now, null);
  }

  /** Reemplaza PIN y secreto de un dispositivo ya configurado y levanta cualquier bloqueo. */
  public DevicePin reconfigure(String newPinHash, String newDeviceSecretHash, Instant now) {
    return new DevicePin(
        pinId, username, deviceId, newPinHash, newDeviceSecretHash, 0, null, createdAt, now);
  }

  public boolean isLockedAt(Instant now) {
    return lockedUntil != null && now.isBefore(lockedUntil);
  }

  /**
   * Al llegar a {@code maxFailedAttempts} bloquea el PIN por {@code lockDuration} y reinicia el
   * contador, así que al vencer el bloqueo hay otra tanda completa de intentos.
   */
  public DevicePin registerFailedAttempt(
      Instant now, int maxFailedAttempts, Duration lockDuration) {
    int attempts = failedAttempts + 1;
    if (attempts >= maxFailedAttempts) {
      return withAttempts(0, now.plus(lockDuration), now);
    }
    return withAttempts(attempts, null, now);
  }

  public DevicePin registerSuccessfulAttempt(Instant now) {
    return withAttempts(0, null, now);
  }

  private DevicePin withAttempts(int attempts, Instant newLockedUntil, Instant now) {
    return new DevicePin(
        pinId,
        username,
        deviceId,
        pinHash,
        deviceSecretHash,
        attempts,
        newLockedUntil,
        createdAt,
        now);
  }
}
