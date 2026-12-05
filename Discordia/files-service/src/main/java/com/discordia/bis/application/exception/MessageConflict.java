package com.discordia.bis.application.exception;

public final class MessageConflict extends RuntimeException {
  public MessageConflict() {
    super("Message identity conflicts with durable state");
  }

  public MessageConflict(Throwable cause) {
    super("Message identity conflicts with durable state", cause);
  }
}
