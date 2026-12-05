package com.discordia.bis.application.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidValidationRequest extends IllegalArgumentException {
  public InvalidValidationRequest() {
    super("Validation requires upload, time and transport identity");
  }

  public InvalidValidationRequest(Throwable cause) {
    super("Validation requires upload, time and transport identity", cause);
  }
}
