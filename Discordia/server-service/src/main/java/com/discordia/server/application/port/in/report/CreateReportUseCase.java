package com.discordia.server.application.port.in.report;

import com.discordia.server.application.command.report.CreateReportCommand;
import com.discordia.server.domain.model.ServerReport;

public interface CreateReportUseCase {
  ServerReport execute(CreateReportCommand command, String requesterUsername);
}
