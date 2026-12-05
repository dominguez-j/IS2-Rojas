package com.discordia.server.adapter.in.web.dto.channel;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

@Schema(
    description =
        "Directorio de menciones de un canal, consumido internamente por Messaging: miembros que "
            + "pueden verlo, roles mencionables y permiso para @everyone.")
public record InternalChannelMentionTargetsResponse(
    @Schema(description = "Identificador del canal") UUID channelId,
    @Schema(description = "Identificador del servidor dueño del canal") UUID serverId,
    @Schema(
            description = "Si el autor tiene mention_everyone (o administrator) en este canal",
            example = "true")
        boolean canMentionEveryone,
    @Schema(
            description = "Roles mencionables con al menos un miembro visible, sin @everyone",
            example = "[\"Moderador\", \"Staff\"]")
        List<String> roles,
    @Schema(description = "Miembros que pueden ver el canal, ordenados por username")
        List<InternalMentionTargetResponse> members) {}
