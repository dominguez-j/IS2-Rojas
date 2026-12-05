package com.discordia.server.application.usecase.report;

import com.discordia.server.application.command.report.ResolveReportCommand;
import com.discordia.server.application.port.in.report.ResolveReportUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.report.ReportNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ServerReport;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Marca un reporte como resuelto o descartado. Exige {@code manage_reports} (o ser propietario).
 */
@Service
public class ResolveReportService implements ResolveReportUseCase {

  private final ServerReportRepositoryPort reports;
  private final ServerPermissionVerifier permissionVerifier;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public ResolveReportService(
      ServerReportRepositoryPort reports,
      ServerPermissionVerifier permissionVerifier,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.reports = reports;
    this.permissionVerifier = permissionVerifier;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public ServerReport execute(ResolveReportCommand command, String requesterUsername) {
    permissionVerifier.require(command.serverId(), requesterUsername, Permission.MANAGE_REPORTS);

    ServerReport report =
        reports
            .findByIdAndServerId(command.reportId(), command.serverId())
            .orElseThrow(
                () ->
                    new ReportNotFoundException(
                        "Report not found with id "
                            + command.reportId()
                            + " in server "
                            + command.serverId()));

    // Audit log
    audit.log(
        ModerationAuditEntry.forReportResolution(
            report.serverId(),
            requesterUsername,
            ModerationAction.REPORT_RESOLVED,
            report.reportId(),
            command.status().code(),
            null,
            clock.instant()));

    return reports.save(report.withStatus(command.status()));
  }
}
