package com.discordia.bis.application.exception;

/** El reclamo no tiene un evento outbox que permita consolidar la publicación. */
public final class MissingOutboxEvent extends IllegalStateException {
  public MissingOutboxEvent() {
    super("Claim has no publishable outbox event");
  }

  public MissingOutboxEvent(Throwable cause) {
    super("Claim has no publishable outbox event", cause);
  }
}
