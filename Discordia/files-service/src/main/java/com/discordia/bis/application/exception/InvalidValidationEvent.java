package com.discordia.bis.application.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidValidationEvent extends IllegalArgumentException {
  public InvalidValidationEvent() {
    super("Validation event violates the contract");
  }

  public InvalidValidationEvent(Throwable cause) {
    super("Validation event violates the contract", cause);
  }
}
