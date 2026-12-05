package com.discordia.user.domain.exception;

/**
 * La operación no corresponde al estado actual del segundo factor (activo, pendiente o ausente).
 */
public class TwoFactorStateException extends RuntimeException {
  public TwoFactorStateException(String message) {
    super(message);
  }
}
