package com.discordia.server.adapter.in.web.dto.icon;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(
    name = "ServerIconResponse",
    description =
        "Ícono vigente de un servidor con URLs de lectura firmadas. En la lista de íconos solo se"
            + " firma la miniatura, o el original mientras no haya miniatura.")
public record ServerIconResponse(
    UUID serverId,
    UUID uploadId,
    @Schema(description = "Original; puede ser nulo en la lista de íconos", nullable = true)
        String imageUrl,
    @Schema(description = "Miniatura WebP; nula mientras no esté disponible", nullable = true)
        String thumbnailUrl,
    ServerIconCropResponse crop,
    @Schema(description = "Vencimiento de las URLs (RFC 3339 UTC)") String urlsExpireAt) {}
