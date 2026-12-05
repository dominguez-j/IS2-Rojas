package com.discordia.server.application.usecase.report;

import com.discordia.server.application.command.report.ListServerReportsCommand;
import com.discordia.server.application.port.in.report.ListServerReportsUseCase;
import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ServerReport;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Lista los reportes de un servidor, del más reciente al más viejo. Exige {@code manage_reports} (o
 * ser propietario): la lista expone quién reporta qué, así que la protección vive acá y no en el
 * cliente.
 */
@Service
public class ListServerReportsService implements ListServerReportsUseCase {

  private final ServerReportRepositoryPort reports;
  private final ServerPermissionVerifier permissionVerifier;

  public ListServerReportsService(
      ServerReportRepositoryPort reports, ServerPermissionVerifier permissionVerifier) {
    this.reports = reports;
    this.permissionVerifier = permissionVerifier;
  }

  @Override
  public List<ServerReport> execute(ListServerReportsCommand command, String requesterUsername) {
    permissionVerifier.require(command.serverId(), requesterUsername, Permission.MANAGE_REPORTS);
    if (command.status() == null) {
      return reports.findByServerIdOrderByCreatedAtDesc(command.serverId());
    }
    return reports.findByServerIdAndStatusOrderByCreatedAtDesc(
        command.serverId(), command.status());
  }
}
