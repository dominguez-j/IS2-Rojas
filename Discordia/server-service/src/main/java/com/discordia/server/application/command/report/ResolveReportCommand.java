package com.discordia.server.application.command.report;

import com.discordia.server.domain.model.ReportStatus;
import java.util.UUID;

/** Resolución de un reporte: se lo marca resuelto o descartado. */
public record ResolveReportCommand(UUID serverId, Long reportId, ReportStatus status) {}
