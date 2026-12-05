package com.discordia.server.application.command.icon;

import java.util.UUID;

/** Resultado terminal de la miniatura: disponible con su objeto, o fallida. */
public record ApplyServerIconThumbnailCommand(
    UUID uploadId, boolean available, String thumbnailObject) {}
