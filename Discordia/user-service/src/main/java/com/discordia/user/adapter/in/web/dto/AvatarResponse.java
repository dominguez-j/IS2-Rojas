package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

public record AvatarResponse(
    @Schema(
            types = {"string", "null"},
            format = "uuid")
        UUID uploadId,
    @Schema(types = {"string", "null"}) String url,
    @Schema(
            types = {"string", "null"},
            format = "date-time")
        Instant expiresAt,
    String fallbackColor,
    @Schema(types = {"object", "null"}) AvatarCropResponse crop) {
  public AvatarResponse(UUID uploadId, String url, Instant expiresAt, String fallbackColor) {
    this(uploadId, url, expiresAt, fallbackColor, null);
  }
}
