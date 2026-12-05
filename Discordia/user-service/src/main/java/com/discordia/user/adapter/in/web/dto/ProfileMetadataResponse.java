package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(name = "ProfileMetadataResponse", description = "Metadatos temporales de un perfil.")
public record ProfileMetadataResponse(
    @Schema(description = "Fecha de creación (RFC 3339 UTC)") Instant createdAt,
    @Schema(
            description = "Fecha de la última actualización (RFC 3339 UTC); nula si nunca se editó",
            types = {"string", "null"})
        Instant updatedAt,
    @Schema(
            description = "Fecha de borrado lógico; nula si el perfil está activo",
            types = {"string", "null"})
        Instant deletedAt) {}
