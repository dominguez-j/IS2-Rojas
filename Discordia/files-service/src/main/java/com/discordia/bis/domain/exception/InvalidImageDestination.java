package com.discordia.bis.domain.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidImageDestination extends IllegalArgumentException {
  public InvalidImageDestination() {
    super("Destination must belong to the upload");
  }

  public InvalidImageDestination(Throwable cause) {
    super("Destination must belong to the upload", cause);
  }
}
