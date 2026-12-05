package com.discordia.user.domain.exception;

/** Un usuario no puede bloquearse a sí mismo. */
public class CannotBlockSelfException extends RuntimeException {

  public CannotBlockSelfException(String message) {
    super(message);
  }
}
