package com.discordia.server.application.port.in.report;

import com.discordia.server.application.command.report.ListServerReportsGroupedCommand;
import com.discordia.server.domain.model.ServerReportGroup;
import java.util.List;

/** Caso de uso para listar reportes agrupados por target. */
public interface ListServerReportsGroupedUseCase {
  List<ServerReportGroup> execute(
      ListServerReportsGroupedCommand command, String requesterUsername);
}
