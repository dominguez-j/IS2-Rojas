package com.discordia.bis.adapter.exception;

public final class InvalidSubscriberReceiver extends IllegalArgumentException {
  public InvalidSubscriberReceiver() {
    super("A Pub/Sub receiver is required");
  }
}
