package com.discordia.server.adapter.in.web.dto.server;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(name = "ServerResponse", description = "Datos de un servidor de Discordia.")
public record ServerResponse(
    @Schema(description = "Identificador del servidor") UUID serverId,
    @Schema(description = "Nombre del servidor", example = "Comunidad Dev") String name,
    @Schema(
            description = "Descripción del servidor; nula si no se definió",
            types = {"string", "null"})
        String description,
    @Schema(description = "Username del propietario") String ownerUsername,
    @Schema(
            description =
                "ID del rol por defecto del servidor; es @everyone salvo que se haya configurado un rol extra",
            types = {"integer", "null"})
        Long defaultRoleId,
    @Schema(description = "Fecha de creación (RFC 3339 UTC)") Instant createdAt,
    @Schema(description = "Fecha de la última actualización (RFC 3339 UTC)") Instant updatedAt) {}
