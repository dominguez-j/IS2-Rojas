package com.discordia.bis.application.result;

import java.time.Duration;
import java.util.Optional;

public record PublicationResult(boolean confirmed, Optional<Duration> retryDelay) {
  public PublicationResult(boolean confirmed) {
    this(confirmed, Optional.empty());
  }
}
