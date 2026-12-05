package com.discordia.server.adapter.in.web.dto.emoji;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

@Schema(
    name = "EmojiUploadResponse",
    description = "Emoji pendiente y la URL firmada para subir su archivo con PUT.")
public record EmojiUploadResponse(
    @Schema(description = "Emoji reservado, en estado PENDING") ServerEmojiResponse emoji,
    @Schema(description = "Permiso de carga") Upload upload) {

  @Schema(name = "EmojiUpload", description = "Carga firmada del archivo.")
  public record Upload(
      @Schema(description = "URL firmada") String url,
      @Schema(description = "Método HTTP de la carga", example = "PUT") String method,
      @Schema(description = "Headers que hay que mandar tal cual en el PUT")
          Map<String, String> headers,
      @Schema(description = "Vencimiento de la URL (RFC 3339 UTC)") String expiresAt) {}
}
