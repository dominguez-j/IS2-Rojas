package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(
    name = "DevicePinResponse",
    description =
        "Credencial del dispositivo para ingresar con PIN. El secreto se entrega una sola vez y "
            + "el dispositivo debe guardarlo en almacenamiento seguro.")
public record DevicePinResponse(
    @Schema(description = "Identificador del dispositivo configurado") String deviceId,
    @Schema(description = "Secreto del dispositivo, requerido junto al PIN para ingresar")
        String deviceSecret) {
  @Override
  public String toString() {
    return "DevicePinResponse[deviceId=" + deviceId + "]";
  }
}
