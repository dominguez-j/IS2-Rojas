package com.discordia.server.adapter.in.web.dto.server;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Reporte y eventual resolución incluidos en un expediente.")
public record AdminInvestigationReportResponse(
    Long reportId,
    UUID serverId,
    String serverName,
    String reporter,
    String targetType,
    String targetRef,
    String reason,
    @Schema(description = "Extracto del mensaje; null para reportes de usuario", nullable = true)
        String context,
    String status,
    Instant createdAt,
    @Schema(
            description = "Moderador que lo resolvió; null mientras está pendiente",
            nullable = true)
        String resolvedBy,
    @Schema(
            description = "Fecha de resolución (RFC 3339 UTC); null mientras está pendiente",
            nullable = true)
        Instant resolvedAt,
    @Schema(
            description = "Acción aplicada; null si no se resolvió o no hubo acción",
            nullable = true)
        String actionTaken,
    @Schema(description = "Detalle de la acción; null si no aplica", nullable = true)
        String actionDetails) {}
