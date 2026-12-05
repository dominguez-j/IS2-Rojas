package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(
    name = "ConfirmTwoFactorRequest",
    description = "Código generado por la app autenticadora para confirmar la activación.")
public record ConfirmTwoFactorRequest(
    @Schema(description = "Código TOTP de 6 dígitos", example = "482915")
        @NotBlank
        @Pattern(regexp = "^\\d{6}$")
        String code) {
  @Override
  public String toString() {
    return "ConfirmTwoFactorRequest[]";
  }
}
