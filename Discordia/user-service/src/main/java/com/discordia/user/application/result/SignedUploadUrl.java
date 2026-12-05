package com.discordia.user.application.result;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record SignedUploadUrl(
    UUID uploadId,
    String url,
    Instant expiresAt,
    Map<String, String> headers,
    String bucket,
    String objectName) {
  public SignedUploadUrl {
    headers = Map.copyOf(headers);
  }
}
