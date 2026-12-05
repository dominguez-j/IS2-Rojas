package com.discordia.server.application.port.in.report;

import com.discordia.server.application.command.report.ResolveReportWithActionsCommand;
import com.discordia.server.domain.model.ServerReport;

/** Caso de uso para resolver un reporte con acciones opcionales. */
public interface ResolveReportWithActionsUseCase {
  ServerReport execute(ResolveReportWithActionsCommand command, String requesterUsername);
}
