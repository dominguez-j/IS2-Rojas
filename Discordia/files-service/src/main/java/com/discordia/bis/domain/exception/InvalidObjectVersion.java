package com.discordia.bis.domain.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidObjectVersion extends IllegalArgumentException {
  public InvalidObjectVersion() {
    super("An exact object version is required");
  }

  public InvalidObjectVersion(Throwable cause) {
    super("An exact object version is required", cause);
  }
}
