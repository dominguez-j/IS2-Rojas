package com.discordia.bis.adapter.exception;

/** Descriptive failure with a constant, safe message. */
public final class IncompleteImageDownload extends IllegalStateException {
  public IncompleteImageDownload() {
    super("Exact generation download was incomplete");
  }

  public IncompleteImageDownload(Throwable cause) {
    super("Exact generation download was incomplete", cause);
  }
}
