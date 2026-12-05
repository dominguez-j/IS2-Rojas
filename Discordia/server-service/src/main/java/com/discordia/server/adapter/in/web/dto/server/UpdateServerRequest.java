package com.discordia.server.adapter.in.web.dto.server;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(
    name = "UpdateServerRequest",
    description = "Campos mutables de un servidor. Todos los campos son opcionales.")
public record UpdateServerRequest(
    @Schema(description = "Nuevo nombre del servidor", example = "Comunidad Dev")
        @Size(min = 1, max = 100, message = "Server name must be between 1 and 100 characters")
        @Pattern(regexp = "^[^\\u0000]*$", message = "Server name contains unsupported characters")
        String name,
    @Schema(description = "Nueva descripción del servidor")
        @Size(max = 1024, message = "Server description cannot exceed 1024 characters")
        @Pattern(regexp = "^[^\\u0000]*$", message = "Description contains unsupported characters")
        String description,
    @Schema(description = "ID del rol por defecto para nuevos miembros", example = "1")
        Long defaultRoleId) {}
