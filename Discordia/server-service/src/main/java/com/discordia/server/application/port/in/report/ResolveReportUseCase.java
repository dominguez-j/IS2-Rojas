package com.discordia.server.application.port.in.report;

import com.discordia.server.application.command.report.ResolveReportCommand;
import com.discordia.server.domain.model.ServerReport;

public interface ResolveReportUseCase {
  ServerReport execute(ResolveReportCommand command, String requesterUsername);
}
