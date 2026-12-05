package com.discordia.server.adapter.in.web.dto.server;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Detalle de un servidor para el usuario autenticado: los datos de {@link ServerResponse} más sus
 * permisos efectivos, para que el cliente sepa qué secciones de configuración puede mostrar sin
 * re-derivar los permisos de la lista de roles.
 */
@Schema(
    name = "ServerDetailResponse",
    description = "Datos de un servidor y permisos efectivos del usuario autenticado.")
public record ServerDetailResponse(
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
    @Schema(description = "Fecha de la última actualización (RFC 3339 UTC)") Instant updatedAt,
    @Schema(
            description =
                "Códigos de los permisos efectivos del usuario autenticado sobre el servidor, en el "
                    + "orden del catálogo. El propietario ve únicamente 'administrator' (que concede "
                    + "el catálogo completo); un no miembro ve la lista vacía.")
        List<String> myPermissions) {}
