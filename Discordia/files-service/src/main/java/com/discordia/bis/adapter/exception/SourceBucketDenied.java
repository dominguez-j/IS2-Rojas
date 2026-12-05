package com.discordia.bis.adapter.exception;

/** Descriptive failure with a constant, safe message. */
public final class SourceBucketDenied extends IllegalArgumentException {
  public SourceBucketDenied() {
    super("Source bucket is outside the allowlist");
  }

  public SourceBucketDenied(Throwable cause) {
    super("Source bucket is outside the allowlist", cause);
  }
}
