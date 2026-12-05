package com.discordia.bis.application.result;

import com.discordia.bis.application.exception.InvalidOperationResult;
import java.time.Duration;
import java.util.Optional;

public record PublicationFailureResult(
    boolean recorded, boolean exhausted, Optional<Duration> retryDelay) {
  public PublicationFailureResult {
    if (exhausted && !recorded) throw new InvalidOperationResult();
  }
}
