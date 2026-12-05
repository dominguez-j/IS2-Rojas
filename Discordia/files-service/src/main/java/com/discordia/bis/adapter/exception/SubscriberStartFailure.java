package com.discordia.bis.adapter.exception;

/** Descriptive failure with a constant, safe message. */
public final class SubscriberStartFailure extends IllegalStateException {
  public SubscriberStartFailure() {
    super("Pub/Sub subscriber failed to start");
  }

  public SubscriberStartFailure(Throwable cause) {
    super("Pub/Sub subscriber failed to start", cause);
  }
}
