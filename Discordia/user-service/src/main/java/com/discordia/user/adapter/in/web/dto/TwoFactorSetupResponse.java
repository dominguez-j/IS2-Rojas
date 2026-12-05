package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(
    name = "TwoFactorSetupResponse",
    description =
        "Secreto TOTP pendiente de confirmar. El cliente muestra el QR con otpauthUri y, como "
            + "alternativa, el secreto para cargarlo a mano en la app autenticadora.")
public record TwoFactorSetupResponse(
    @Schema(description = "Secreto en base32", example = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP")
        String secret,
    @Schema(
            description = "URI que se codifica en el QR",
            example = "otpauth://totp/Discordia:testuser?secret=JBSWY3DPEHPK3PXP&issuer=Discordia")
        String otpauthUri) {
  @Override
  public String toString() {
    return "TwoFactorSetupResponse[]";
  }
}
