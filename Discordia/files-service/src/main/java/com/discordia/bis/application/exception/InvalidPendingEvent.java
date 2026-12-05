package com.discordia.bis.application.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidPendingEvent extends IllegalArgumentException {
  public InvalidPendingEvent() {
    super("A bounded complete event is required");
  }

  public InvalidPendingEvent(Throwable cause) {
    super("A bounded complete event is required", cause);
  }
}
