package com.discordia.user.application.result;

import com.discordia.user.domain.model.valueObject.AvatarCrop;
import java.time.Instant;
import java.util.UUID;

public record AvatarDetails(
    UUID uploadId, String url, Instant expiresAt, String fallbackColor, AvatarCrop crop) {
  public AvatarDetails(UUID uploadId, String url, Instant expiresAt, String fallbackColor) {
    this(uploadId, url, expiresAt, fallbackColor, null);
  }
}
