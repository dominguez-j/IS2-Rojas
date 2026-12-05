package com.discordia.bis.configuration.deletion;

import com.discordia.bis.application.exception.InvalidTaskParameters;
import java.time.Duration;

public record DeletionProperties(int concurrency, Duration lease) {
  public DeletionProperties {
    if (concurrency < 1
        || concurrency > 32
        || lease == null
        || lease.compareTo(Duration.ofSeconds(30)) < 0) throw new InvalidTaskParameters();
  }
}
