package com.discordia.bis.application.result;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Permiso temporal para cargar el objeto pendiente de un avatar. */
public record AvatarUploadGrant(
    UUID uploadId,
    URI url,
    Map<String, String> headers,
    Instant expiresAt,
    String bucket,
    String object) {
  public AvatarUploadGrant {
    headers = Map.copyOf(headers);
  }
}
