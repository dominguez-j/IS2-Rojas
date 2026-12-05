package com.discordia.user.domain.exception;

/** La contraseña reingresada para confirmar una operación sensible no coincide. */
public class PasswordMismatchException extends RuntimeException {
  public PasswordMismatchException() {
    super("invalid_password");
  }
}
