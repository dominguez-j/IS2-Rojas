package com.discordia.bis.application.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidSourceImage extends IllegalArgumentException {
  public InvalidSourceImage() {
    super("A nonnegative size and immutable bytes are required");
  }

  public InvalidSourceImage(Throwable cause) {
    super("A nonnegative size and immutable bytes are required", cause);
  }
}
