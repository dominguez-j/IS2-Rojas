package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(
    name = "FederatedIdentityVerificationRequest",
    description = "Credenciales de un proveedor federado a verificar por autenticación interna.")
public record FederatedIdentityVerificationRequest(
    @Schema(description = "Proveedor federado que emitió el token", example = "google")
        @NotBlank
        @Size(max = 32)
        String provider,
    @Schema(description = "Token de identidad emitido por el proveedor federado")
        @NotBlank
        @Size(max = 4096)
        String idToken) {}
