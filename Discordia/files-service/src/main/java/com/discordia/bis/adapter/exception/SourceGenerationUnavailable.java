package com.discordia.bis.adapter.exception;

/** Descriptive failure with a constant, safe message. */
public final class SourceGenerationUnavailable extends IllegalStateException {
  public SourceGenerationUnavailable() {
    super("Source generation is unavailable");
  }

  public SourceGenerationUnavailable(Throwable cause) {
    super("Source generation is unavailable", cause);
  }
}
