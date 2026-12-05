package com.discordia.server.application.port.in.report;

import com.discordia.server.application.command.report.ListServerReportsCommand;
import com.discordia.server.domain.model.ServerReport;
import java.util.List;

public interface ListServerReportsUseCase {
  List<ServerReport> execute(ListServerReportsCommand command, String requesterUsername);
}
