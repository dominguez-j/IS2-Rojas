package com.discordia.server.adapter.in.web.dto.channel;

import com.discordia.server.domain.model.Channel.ChannelType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

@Schema(
    description =
        "Autorización de un usuario sobre un canal, consumida internamente por Messaging.")
public record InternalChannelAuthorizationResponse(
    @Schema(description = "Identificador del canal") UUID channelId,
    @Schema(description = "Identificador del servidor dueño del canal") UUID serverId,
    @Schema(description = "Tipo de canal", example = "TEXT") ChannelType type,
    @Schema(
            description =
                "Permisos efectivos del usuario. administrator concede el catálogo completo; "
                    + "una lista vacía indica que no es miembro ni propietario.",
            example = "[\"send_messages\", \"view_channels\"]")
        List<String> permissions,
    @Schema(
            description = "Palabras prohibidas del servidor (normalizadas a minúsculas).",
            example = "[\"insulto\", \"spam\"]")
        List<String> blockedWords) {}
