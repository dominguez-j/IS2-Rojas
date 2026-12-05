package com.discordia.user.domain.exception;

public class InvalidRecoveryTokenException extends RuntimeException {
  public InvalidRecoveryTokenException() {
    super("Recovery token is invalid or expired");
  }
}
