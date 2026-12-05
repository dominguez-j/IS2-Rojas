package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(
    name = "PublicUserResponse",
    description = "Datos públicos mínimos de una cuenta de usuario.")
public record PublicUserResponse(
    @Schema(description = "Username normalizado", example = "testuser") String username,
    @Schema(description = "Fecha de creación (RFC 3339 UTC)") Instant createdAt) {}
