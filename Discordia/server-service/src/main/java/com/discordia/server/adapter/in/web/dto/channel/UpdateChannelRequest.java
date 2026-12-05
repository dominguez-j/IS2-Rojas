package com.discordia.server.adapter.in.web.dto.channel;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@Schema(
    name = "UpdateChannelRequest",
    description = "Campos mutables de un canal. Todos los campos son opcionales.")
public record UpdateChannelRequest(
    @Schema(description = "Nuevo nombre del canal", example = "general")
        @Size(min = 1, max = 30, message = "Channel name must be between 1 and 30 characters")
        @Pattern(regexp = "^[^\\u0000]*$", message = "Channel name contains unsupported characters")
        String name,
    @Schema(description = "Nuevo tema del canal")
        @Size(max = 30, message = "Channel topic cannot exceed 30 characters")
        @Pattern(
            regexp = "^[^\\u0000]*$",
            message = "Channel topic contains unsupported characters")
        String topic,
    @Schema(
            description =
                "Nueva posición del canal contando solo los canales visibles para el solicitante"
                    + " dentro de su categoría o sección general")
        @PositiveOrZero(message = "Channel position must not be negative")
        Integer position) {}
