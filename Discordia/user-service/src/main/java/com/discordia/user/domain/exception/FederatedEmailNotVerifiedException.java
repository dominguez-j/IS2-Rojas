package com.discordia.user.domain.exception;

public class FederatedEmailNotVerifiedException extends RuntimeException {
  public FederatedEmailNotVerifiedException(String message) {
    super(message);
  }
}
