package com.discordia.bis.domain.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidImageRejection extends IllegalArgumentException {
  public InvalidImageRejection() {
    super("A bounded rejection reason and nonnegative size are required");
  }

  public InvalidImageRejection(Throwable cause) {
    super("A bounded rejection reason and nonnegative size are required", cause);
  }
}
