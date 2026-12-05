package com.discordia.server.adapter.in.web.dto.icon;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;
import java.util.UUID;

@Schema(
    name = "ServerIconUploadResponse",
    description = "Intento de carga pendiente y la URL firmada para subir su archivo con PUT.")
public record ServerIconUploadResponse(
    UUID uploadId,
    @Schema(description = "Estado del intento", example = "PENDING") String status,
    @Schema(description = "Permiso de carga") Upload upload) {

  @Schema(name = "ServerIconUpload", description = "Carga firmada del archivo.")
  public record Upload(
      @Schema(description = "URL firmada") String url,
      @Schema(description = "Método HTTP de la carga", example = "PUT") String method,
      @Schema(description = "Headers que hay que mandar tal cual en el PUT")
          Map<String, String> headers,
      @Schema(description = "Vencimiento de la URL (RFC 3339 UTC)") String expiresAt) {}
}
