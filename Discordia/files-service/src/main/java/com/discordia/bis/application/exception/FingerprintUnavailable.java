package com.discordia.bis.application.exception;

/** Descriptive failure with a constant, safe message. */
public final class FingerprintUnavailable extends IllegalStateException {
  public FingerprintUnavailable() {
    super("Message fingerprint algorithm is unavailable");
  }

  public FingerprintUnavailable(Throwable cause) {
    super("Message fingerprint algorithm is unavailable", cause);
  }
}
