package com.discordia.user.application.result;

import com.discordia.user.domain.model.valueObject.AvatarCrop;
import java.time.Instant;
import java.util.UUID;

/** Miniatura servible o metadatos del avatar vigente cuando todavía no hay una. */
public record AvatarThumbnailDetails(
    UUID uploadId,
    String url,
    Instant expiresAt,
    Integer width,
    Integer height,
    AvatarCrop crop,
    String fallbackColor) {}
