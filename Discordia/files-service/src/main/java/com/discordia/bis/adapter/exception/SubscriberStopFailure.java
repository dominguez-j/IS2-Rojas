package com.discordia.bis.adapter.exception;

public final class SubscriberStopFailure extends IllegalStateException {
  public SubscriberStopFailure(Throwable cause) {
    super("Pub/Sub subscriber could not stop", cause);
  }
}
