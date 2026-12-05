package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(name = "AdminUserResponse", description = "Datos de una cuenta vistos por backoffice.")
public record AdminUserResponse(
    @Schema(description = "Username normalizado", example = "testuser") String username,
    @Schema(description = "Email de la cuenta", example = "owner@example.com") String email,
    @Schema(description = "Estado de la cuenta", example = "ACTIVE") String status,
    @Schema(description = "Rol de plataforma", example = "USER") String role,
    @Schema(description = "Fecha de creación (RFC 3339 UTC)") Instant createdAt) {}
