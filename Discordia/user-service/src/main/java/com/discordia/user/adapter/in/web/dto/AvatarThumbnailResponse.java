package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/** Miniatura servible o, si todavía no existe, los metadatos del avatar vigente. */
public record AvatarThumbnailResponse(
    @Schema(
            types = {"string", "null"},
            format = "uuid")
        UUID uploadId,
    @Schema(types = {"string", "null"}) String url,
    @Schema(
            types = {"string", "null"},
            format = "date-time")
        Instant expiresAt,
    @Schema(types = {"integer", "null"}) Integer width,
    @Schema(types = {"integer", "null"}) Integer height,
    @Schema(types = {"object", "null"}) AvatarCropResponse crop,
    String fallbackColor) {}
