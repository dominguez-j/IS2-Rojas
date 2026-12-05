package com.discordia.server.adapter.in.web.dto.emoji;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(
    name = "ServerEmojisResponse",
    description = "Emojis del servidor, su capacidad y si el viewer puede gestionarlos.")
public record ServerEmojisResponse(
    @Schema(
            description =
                "Emojis del servidor: los que tienen imagen (incluidos los eliminados, con available"
                    + " = false) y, para quien gestiona, también los pendientes y rechazados")
        List<ServerEmojiResponse> emojis,
    @Schema(description = "Lugares ocupados: disponibles más pendientes", example = "12") long used,
    @Schema(description = "Cantidad máxima de lugares", example = "50") int capacity,
    @Schema(description = "Si el viewer tiene manage_emojis y puede cargar o eliminar")
        boolean canManage) {}
