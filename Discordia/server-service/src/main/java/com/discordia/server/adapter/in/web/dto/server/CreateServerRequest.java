package com.discordia.server.adapter.in.web.dto.server;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "CreateServerRequest", description = "Datos para crear un servidor.")
public record CreateServerRequest(
    @Schema(description = "Nombre del servidor", example = "Comunidad Dev")
        @NotBlank(message = "Server name is required")
        @Size(min = 1, max = 100, message = "Server name must be between 1 and 100 characters")
        @Pattern(regexp = "^[^\\u0000]*$", message = "Server name contains unsupported characters")
        String name,
    @Schema(description = "Descripción opcional del servidor", example = "Servidor de pruebas")
        @Size(max = 1024, message = "Description cannot exceed 1024 characters")
        @Pattern(regexp = "^[^\\u0000]*$", message = "Description contains unsupported characters")
        String description) {}
