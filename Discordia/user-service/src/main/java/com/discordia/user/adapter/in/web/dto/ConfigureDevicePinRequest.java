package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(
    name = "ConfigureDevicePinRequest",
    description = "PIN numérico a asociar con la cuenta autenticada en un dispositivo.")
public record ConfigureDevicePinRequest(
    @Schema(
            description = "Identificador que el dispositivo genera y conserva",
            example = "3f2b8c1e-4d5a-4b6c-9e8f-0a1b2c3d4e5f")
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9-]{8,64}$")
        String deviceId,
    @Schema(description = "PIN de 6 a 12 dígitos", example = "482915")
        @NotBlank
        @Pattern(regexp = "^\\d{6,12}$")
        String pin,
    @Schema(
            description =
                "Contraseña actual. Un PIN da un acceso que no vence, así que el access token solo"
                    + " no alcanza para configurarlo")
        @NotBlank
        @Size(max = 128)
        String password,
    @Schema(
            description =
                "Código TOTP o de recuperación; obligatorio si la cuenta tiene el 2FA activo",
            nullable = true)
        @Size(max = 32)
        String twoFactorCode) {
  @Override
  public String toString() {
    return "ConfigureDevicePinRequest[deviceId=" + deviceId + "]";
  }
}
