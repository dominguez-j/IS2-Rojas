package com.discordia.bis.application.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidTaskParameters extends IllegalArgumentException {
  public InvalidTaskParameters() {
    super("Task identity, capacity and lease must be valid");
  }

  public InvalidTaskParameters(Throwable cause) {
    super("Task identity, capacity and lease must be valid", cause);
  }
}
