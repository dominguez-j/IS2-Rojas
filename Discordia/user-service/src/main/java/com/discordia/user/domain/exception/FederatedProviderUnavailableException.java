package com.discordia.user.domain.exception;

public class FederatedProviderUnavailableException extends RuntimeException {
  public FederatedProviderUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
