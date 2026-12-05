package com.discordia.bis.configuration.exception;

public final class InvalidBucketConfiguration extends IllegalArgumentException {
  public InvalidBucketConfiguration() {
    super("Pending and validated buckets must differ");
  }
}
