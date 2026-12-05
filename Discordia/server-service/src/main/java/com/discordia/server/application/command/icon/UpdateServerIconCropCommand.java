package com.discordia.server.application.command.icon;

import com.discordia.server.domain.model.IconCrop;
import java.util.UUID;

/** Cambia el recorte del ícono vigente; {@code uploadId} evita pisar un ícono que ya cambió. */
public record UpdateServerIconCropCommand(
    UUID serverId, UUID uploadId, IconCrop crop, String requesterUsername) {}
