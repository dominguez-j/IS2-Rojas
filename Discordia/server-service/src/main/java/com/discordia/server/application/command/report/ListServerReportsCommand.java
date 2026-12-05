package com.discordia.server.application.command.report;

import com.discordia.server.domain.model.ReportStatus;
import java.util.UUID;

/** Consulta de los reportes de un servidor. {@code status} nulo lista todos. */
public record ListServerReportsCommand(UUID serverId, ReportStatus status) {}
