package com.discordia.bis.adapter.exception;

/** Descriptive failure with a constant, safe message. */
public final class ImageReaderUnavailable extends IllegalStateException {
  public ImageReaderUnavailable() {
    super("Required image reader is unavailable");
  }

  public ImageReaderUnavailable(Throwable cause) {
    super("Required image reader is unavailable", cause);
  }
}
