package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(
    name = "TwoFactorIdentityVerificationResponse",
    description = "Identidad verificada con el segundo factor.")
public record TwoFactorIdentityVerificationResponse(
    @Schema(description = "Username normalizado", example = "testuser") String username,
    @Schema(description = "Rol de plataforma de la cuenta", example = "USER") String role,
    @Schema(description = "Si se gastó un código de recuperación en lugar de un TOTP")
        boolean recoveryCodeUsed,
    @Schema(description = "Códigos de recuperación sin usar que quedan", example = "9")
        int remainingRecoveryCodes) {}
