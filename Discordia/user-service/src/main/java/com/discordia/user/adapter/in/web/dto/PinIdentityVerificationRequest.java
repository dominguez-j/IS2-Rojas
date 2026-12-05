package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(
    name = "PinIdentityVerificationRequest",
    description = "Credenciales de ingreso con PIN a verificar por autenticación interna.")
public record PinIdentityVerificationRequest(
    @Schema(description = "Identificador del dispositivo") @NotBlank @Size(max = 64)
        String deviceId,
    @Schema(description = "Secreto entregado al configurar el PIN") @NotBlank @Size(max = 128)
        String deviceSecret,
    @Schema(description = "PIN numérico") @NotBlank @Pattern(regexp = "^\\d{1,12}$") String pin) {
  @Override
  public String toString() {
    return "PinIdentityVerificationRequest[deviceId=" + deviceId + "]";
  }
}
