package com.discordia.gateway.auth;

/** users-service bloqueó el PIN del dispositivo; {@code retryAfter} viene de su Retry-After. */
public class PinLockedException extends RuntimeException {
  private final String retryAfter;

  public PinLockedException(String retryAfter) {
    this.retryAfter = retryAfter;
  }

  public String retryAfter() {
    return retryAfter;
  }
}
