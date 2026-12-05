package com.discordia.server.adapter.in.web.dto.server;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(description = "Datos, canales, reportes y resoluciones de un servidor investigado.")
public record AdminServerInvestigationResponse(
    UUID serverId,
    String name,
    @Schema(description = "Descripción del servidor; null si no tiene", nullable = true)
        String description,
    String ownerUsername,
    long memberCount,
    Instant createdAt,
    List<UUID> channelIds,
    List<AdminInvestigationReportResponse> reports) {}
