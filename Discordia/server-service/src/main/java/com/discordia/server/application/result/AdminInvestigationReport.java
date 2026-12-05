package com.discordia.server.application.result;

import java.time.Instant;
import java.util.UUID;

public record AdminInvestigationReport(
    Long reportId,
    UUID serverId,
    String serverName,
    String reporter,
    String targetType,
    String targetRef,
    String reason,
    String context,
    String status,
    Instant createdAt,
    String resolvedBy,
    Instant resolvedAt,
    String actionTaken,
    String actionDetails) {}
