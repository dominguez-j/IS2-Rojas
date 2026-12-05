package com.discordia.server.application.result.icon;

import com.discordia.server.domain.model.IconCrop;
import java.time.Instant;
import java.util.UUID;

/**
 * Ícono vigente de un servidor listo para mostrar. {@code imageUrl} es el original y {@code
 * thumbnailUrl} la miniatura, nula mientras no esté disponible. Ambas vencen en {@code
 * urlsExpireAt}.
 */
public record ServerIconView(
    UUID serverId,
    UUID uploadId,
    String imageUrl,
    String thumbnailUrl,
    IconCrop crop,
    Instant urlsExpireAt) {}
