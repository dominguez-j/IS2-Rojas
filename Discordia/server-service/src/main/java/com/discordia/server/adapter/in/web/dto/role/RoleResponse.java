package com.discordia.server.adapter.in.web.dto.role;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

@Schema(name = "RoleResponse", description = "Datos de un rol de servidor.")
public record RoleResponse(
    @Schema(description = "Identificador del rol") Long roleId,
    @Schema(description = "Identificador del servidor al que pertenece") UUID serverId,
    @Schema(description = "Nombre del rol", example = "Moderador") String name,
    @Schema(description = "Color del rol en hexadecimal", example = "#5B6EF5") String color,
    @Schema(description = "Posición del rol dentro del servidor") int position,
    @Schema(description = "Fecha de creación (RFC 3339 UTC)") String createdAt,
    @Schema(
            description =
                "Códigos de los permisos vigentes del rol, en el orden del catálogo. Puede estar vacío.",
            example = "[\"view_channels\", \"send_messages\"]")
        List<String> permissions) {}
