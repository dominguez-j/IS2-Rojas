package com.discordia.user.domain.exception;

public class InvalidFederatedIdentityException extends RuntimeException {
  public InvalidFederatedIdentityException(String message) {
    super(message);
  }
}
