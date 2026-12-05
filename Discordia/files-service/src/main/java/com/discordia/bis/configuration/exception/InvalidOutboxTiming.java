package com.discordia.bis.configuration.exception;

public final class InvalidOutboxTiming extends IllegalArgumentException {
  public InvalidOutboxTiming() {
    super("Outbox lease must exceed twice the confirmation timeout");
  }
}
