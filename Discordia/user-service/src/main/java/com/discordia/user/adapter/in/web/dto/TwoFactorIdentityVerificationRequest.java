package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(
    name = "TwoFactorIdentityVerificationRequest",
    description =
        "Segundo factor de un login cuya contraseña ya verificó el gateway. El código puede ser "
            + "TOTP o de recuperación.")
public record TwoFactorIdentityVerificationRequest(
    @Schema(description = "Username devuelto por la verificación de contraseña")
        @NotBlank
        @Size(max = 22)
        String username,
    @Schema(description = "Código TOTP de 6 dígitos o código de recuperación xxxx-xxxx")
        @NotBlank
        @Size(max = 32)
        String code) {
  @Override
  public String toString() {
    return "TwoFactorIdentityVerificationRequest[username=" + username + "]";
  }
}
