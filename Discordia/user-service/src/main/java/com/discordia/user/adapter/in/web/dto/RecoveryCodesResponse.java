package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(
    name = "RecoveryCodesResponse",
    description =
        "Códigos de recuperación de un solo uso. Se muestran una única vez: el servicio solo guarda"
            + " su hash.")
public record RecoveryCodesResponse(
    @ArraySchema(
            schema = @Schema(description = "Código con formato xxxx-xxxx", example = "k7mq-2xpd"))
        List<String> recoveryCodes) {
  @Override
  public String toString() {
    return "RecoveryCodesResponse[count=" + recoveryCodes.size() + "]";
  }
}
