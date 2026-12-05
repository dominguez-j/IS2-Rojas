package com.discordia.server.adapter.in.web.dto.channel;

import com.discordia.server.domain.model.Channel.ChannelType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

@Schema(
    name = "CreateChannelRequest",
    description = "Datos para crear un canal dentro de un servidor.")
public record CreateChannelRequest(
    @Schema(description = "Identificador del servidor al que pertenece el canal") @NotNull
        UUID serverId,
    @Schema(description = "Identificador de la categoría; opcional") UUID categoryId,
    @Schema(description = "Nombre del canal", example = "general")
        @NotBlank
        @Size(max = 30, message = "Channel name cannot exceed 30 characters")
        @Pattern(regexp = "^[^\\u0000]*$", message = "Channel name contains unsupported characters")
        String name,
    @Schema(description = "Tipo de canal", example = "TEXT") @NotNull ChannelType type) {}
