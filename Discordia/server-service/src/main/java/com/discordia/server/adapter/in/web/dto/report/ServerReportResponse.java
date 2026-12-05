package com.discordia.server.adapter.in.web.dto.report;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(name = "ServerReportResponse", description = "Reporte de moderación de un servidor.")
public record ServerReportResponse(
    @Schema(description = "Identificador del reporte") Long reportId,
    @Schema(description = "Username de quien reportó") String reporter,
    @Schema(description = "Tipo de contenido reportado (message o user)") String targetType,
    @Schema(description = "Id del mensaje o username del usuario reportado") String targetRef,
    @Schema(
            description = "Canal del mensaje reportado; nulo para reportes de usuario",
            nullable = true)
        java.util.UUID messageChannelId,
    @Schema(description = "Motivo del reporte") String reason,
    @Schema(
            description = "Extracto y autor del mensaje; nulo para reportes de usuario",
            nullable = true)
        String context,
    @Schema(description = "Estado del reporte (pending, resolved o dismissed)") String status,
    @Schema(description = "Momento en que se reportó (RFC 3339 UTC)") Instant createdAt) {
  public ServerReportResponse(
      Long reportId,
      String reporter,
      String targetType,
      String targetRef,
      String reason,
      String context,
      String status,
      Instant createdAt) {
    this(reportId, reporter, targetType, targetRef, null, reason, context, status, createdAt);
  }
}
