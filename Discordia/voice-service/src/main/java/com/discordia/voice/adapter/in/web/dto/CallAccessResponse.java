package com.discordia.voice.adapter.in.web.dto;

import com.discordia.voice.domain.model.CallAccess;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CallAccessResponse", description = "Llamada y acceso a su sala de LiveKit.")
public record CallAccessResponse(
    CallResponse call,
    @Schema(description = "URL de LiveKit a la que se conecta el cliente") String url,
    @Schema(description = "Token de acceso a la sala de la llamada") String token) {

  public static CallAccessResponse from(CallAccess access) {
    return new CallAccessResponse(
        CallResponse.from(access.call()), access.access().url(), access.access().token());
  }
}
