package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(name = "UserResponse", description = "Datos de una cuenta de usuario.")
public record UserResponse(
    @Schema(description = "Username normalizado", example = "testuser") String username,
    @Schema(description = "Email de la cuenta", example = "owner@example.com") String email,
    @Schema(description = "Fecha de creación (RFC 3339 UTC)") Instant createdAt) {}
