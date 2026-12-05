package com.discordia.server.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(
    name = "ProblemDetail",
    description =
        "Estructura de error RFC 9457 (Problem Details) devuelta por las respuestas de error.")
public record ProblemDetail(
    @Schema(description = "URI que identifica el tipo de problema", example = "about:blank")
        String type,
    @Schema(description = "Resumen legible del problema", example = "Not Found") String title,
    @Schema(description = "Código de estado HTTP", example = "404") int status,
    @Schema(description = "Explicación específica del problema") String detail,
    @Schema(
            description = "URI de la instancia que originó el error",
            example = "/api/v1/servers/00000000-0000-0000-0000-000000000000")
        String instance,
    @Schema(
            description = "Momento en que ocurrió el error (RFC 3339 UTC)",
            example = "2026-01-01T00:00:00Z")
        Instant timestamp) {}
