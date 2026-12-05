package com.discordia.bis.adapter.exception;

/** Descriptive failure with a constant, safe message. */
public final class MalformedGcsEvent extends IllegalArgumentException {
  public MalformedGcsEvent() {
    super("GCS notification violates the contract");
  }

  public MalformedGcsEvent(Throwable cause) {
    super("GCS notification violates the contract", cause);
  }
}
