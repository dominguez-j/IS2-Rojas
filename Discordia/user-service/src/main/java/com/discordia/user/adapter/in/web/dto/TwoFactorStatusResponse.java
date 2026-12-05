package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TwoFactorStatusResponse", description = "Estado del segundo factor de la cuenta.")
public record TwoFactorStatusResponse(
    @Schema(description = "Si el login con contraseña pide el segundo factor") boolean enabled,
    @Schema(description = "Códigos de recuperación sin usar", example = "10")
        int remainingRecoveryCodes) {}
