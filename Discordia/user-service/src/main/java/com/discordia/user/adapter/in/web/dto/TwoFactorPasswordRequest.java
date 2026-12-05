package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(
    name = "TwoFactorPasswordRequest",
    description = "Contraseña actual, reingresada para confirmar la operación.")
public record TwoFactorPasswordRequest(
    @Schema(description = "Contraseña de la cuenta") @NotBlank @Size(max = 128) String password) {
  @Override
  public String toString() {
    return "TwoFactorPasswordRequest[]";
  }
}
