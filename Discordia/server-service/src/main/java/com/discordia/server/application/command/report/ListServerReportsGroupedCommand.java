package com.discordia.server.application.command.report;

import com.discordia.server.domain.model.ReportStatus;
import java.util.UUID;

/** Comando para listar reportes agrupados por target. */
public record ListServerReportsGroupedCommand(UUID serverId, ReportStatus status) {}
