package com.discordia.server.adapter.in.web.dto.channel;

import com.discordia.server.domain.model.Channel.ChannelType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(name = "ChannelResponse", description = "Datos de un canal de servidor.")
public record ChannelResponse(
    @Schema(description = "Identificador del canal") UUID channelId,
    @Schema(description = "Identificador del servidor al que pertenece") UUID serverId,
    @Schema(
            description = "Identificador de la categoría; opcional",
            types = {"string", "null"})
        UUID categoryId,
    @Schema(description = "Posición del canal dentro de su categoría o sección general")
        int position,
    @Schema(description = "Nombre del canal", example = "general") String name,
    @Schema(
            description = "Tema del canal; nulo si no se definió",
            types = {"string", "null"})
        String topic,
    @Schema(description = "Tipo de canal", example = "TEXT") ChannelType type,
    @Schema(description = "Fecha de creación (RFC 3339 UTC)") String createdAt) {}
