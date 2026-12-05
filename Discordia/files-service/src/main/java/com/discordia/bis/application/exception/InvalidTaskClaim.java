package com.discordia.bis.application.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidTaskClaim extends IllegalArgumentException {
  public InvalidTaskClaim() {
    super("A complete task claim is required");
  }

  public InvalidTaskClaim(Throwable cause) {
    super("A complete task claim is required", cause);
  }
}
