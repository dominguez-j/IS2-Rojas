package com.discordia.user.domain.exception;

public class InvalidTwoFactorCodeException extends RuntimeException {
  public InvalidTwoFactorCodeException() {
    super("Invalid two-factor code");
  }
}
