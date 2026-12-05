package com.discordia.bis.adapter.exception;

/** Descriptive failure with a constant, safe message. */
public final class DestinationProvenanceMismatch extends IllegalStateException {
  public DestinationProvenanceMismatch() {
    super("Destination provenance does not match the validated source");
  }

  public DestinationProvenanceMismatch(Throwable cause) {
    super("Destination provenance does not match the validated source", cause);
  }
}
