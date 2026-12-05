package com.discordia.bis.application.result;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** A short-lived grant to PUT the file at the reserved object key. */
public record MessageUploadGrant(
    UUID uploadId, URI url, Map<String, String> headers, Instant expiresAt) {
  public MessageUploadGrant {
    headers = Map.copyOf(headers);
  }
}
