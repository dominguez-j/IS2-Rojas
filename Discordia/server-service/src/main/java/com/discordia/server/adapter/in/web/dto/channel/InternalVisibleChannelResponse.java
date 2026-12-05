package com.discordia.server.adapter.in.web.dto.channel;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(
    description = "Canal de texto visible para el usuario, consumido internamente por Messaging.")
public record InternalVisibleChannelResponse(
    @Schema(description = "Identificador del canal") UUID channelId,
    @Schema(description = "Identificador del servidor dueño del canal") UUID serverId) {}
