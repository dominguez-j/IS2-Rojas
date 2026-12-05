package com.discordia.bis.adapter.exception;

import java.util.Set;
import lombok.Getter;

/** Descriptive failure with a constant, safe message. */
public final class PublicationNotConfirmed extends IllegalStateException {
  @Getter private final String diagnosticCode;

  public PublicationNotConfirmed() {
    this("UNCONFIRMED", null);
  }

  public PublicationNotConfirmed(Throwable cause) {
    this("UNCONFIRMED", cause);
  }

  public PublicationNotConfirmed(String diagnosticCode, Throwable cause) {
    super("Broker did not confirm a routed publication", cause);
    this.diagnosticCode =
        Set.of(
                    "BROKER_NACK",
                    "UNROUTABLE",
                    "CONFIRMATION_TIMEOUT",
                    "CONFIRMATION_FAILED",
                    "INTERRUPTED")
                .contains(String.valueOf(diagnosticCode))
            ? diagnosticCode
            : "UNCONFIRMED";
  }
}
