package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(
    name = "IdentityVerificationRequest",
    description = "Credenciales a verificar para autenticación interna entre servicios.")
public record IdentityVerificationRequest(
    @Schema(description = "Email o username de la cuenta", example = "owner@example.com")
        @NotBlank
        @Size(max = 40)
        String identifier,
    @Schema(description = "Contraseña de la cuenta") @NotBlank @Size(max = 1024) String password) {}
