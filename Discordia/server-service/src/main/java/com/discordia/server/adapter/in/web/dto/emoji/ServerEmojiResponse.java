package com.discordia.server.adapter.in.web.dto.emoji;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(name = "ServerEmojiResponse", description = "Emoji personalizado de un servidor.")
public record ServerEmojiResponse(
    @Schema(description = "Identificador del emoji") UUID emojiId,
    @Schema(description = "Nombre con el que se escribe como :nombre:", example = "party_parrot")
        String name,
    @Schema(
            description =
                "PENDING (esperando el archivo o su validación), AVAILABLE o REJECTED. Pendientes y"
                    + " rechazados solo los ve quien gestiona emojis",
            example = "AVAILABLE")
        String status,
    @Schema(
            description =
                "URL firmada de lectura, con vencimiento; nula mientras no haya imagen validada",
            nullable = true)
        String imageUrl,
    @Schema(
            description =
                "Verdadero si se puede usar en contenido nuevo. Un emoji eliminado vuelve falso pero"
                    + " conserva su imagen para el contenido histórico")
        boolean available,
    @Schema(description = "Motivo del rechazo del servicio de imágenes, si fue rechazado")
        String rejectionReason,
    @Schema(description = "Username de quien lo cargó") String createdBy,
    @Schema(description = "Fecha de carga (RFC 3339 UTC)") String createdAt) {}
