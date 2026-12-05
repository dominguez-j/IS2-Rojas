package com.discordia.user.domain.exception;

import java.time.Instant;

public class DevicePinLockedException extends RuntimeException {
  private final Instant lockedUntil;

  public DevicePinLockedException(Instant lockedUntil) {
    super("PIN access is temporarily locked");
    this.lockedUntil = lockedUntil;
  }

  public Instant lockedUntil() {
    return lockedUntil;
  }
}
