package com.discordia.user.adapter.in.web.dto;

import com.discordia.user.application.result.VerifiedIdentity;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IdentityVerificationResponse", description = "Identidad verificada de una cuenta.")
public record IdentityVerificationResponse(
    @Schema(description = "Username normalizado", example = "testuser") String username,
    @Schema(description = "Rol de plataforma de la cuenta", example = "USER") String role,
    @Schema(
            description =
                "La contraseña es correcta pero la cuenta tiene 2FA: el gateway no debe emitir la "
                    + "sesión hasta verificar el segundo factor")
        boolean twoFactorRequired) {

  public static IdentityVerificationResponse from(VerifiedIdentity identity) {
    return new IdentityVerificationResponse(
        identity.username().value(), identity.platformRole().name(), identity.twoFactorRequired());
  }
}
