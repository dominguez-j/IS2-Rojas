package com.discordia.bis.domain.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidImageUpload extends IllegalArgumentException {
  public InvalidImageUpload() {
    super("Source must belong to the upload");
  }

  public InvalidImageUpload(Throwable cause) {
    super("Source must belong to the upload", cause);
  }
}
