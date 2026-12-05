package com.discordia.server.adapter.in.web.dto.category;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(name = "CategoryResponse", description = "Datos de una categoría de servidor.")
public record CategoryResponse(
    @Schema(description = "Identificador de la categoría") UUID categoryId,
    @Schema(description = "Identificador del servidor al que pertenece") UUID serverId,
    @Schema(description = "Nombre de la categoría", example = "General") String name,
    @Schema(description = "Posición de la categoría dentro del servidor") int position,
    @Schema(description = "Fecha de creación (RFC 3339 UTC)") String createdAt) {}
