package com.discordia.server.application.usecase.report;

import com.discordia.server.application.command.report.CreateReportCommand;
import com.discordia.server.application.port.in.report.CreateReportUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.report.ReportAlreadyPendingException;
import com.discordia.server.domain.exception.report.ReportInvalidException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerReport;
import com.discordia.server.domain.model.Username;
import java.time.Clock;
import org.springframework.stereotype.Service;

/**
 * Crea un reporte de moderación. Cualquier miembro puede reportar; no exige permiso. Un reporte de
 * usuario valida que el objetivo sea miembro y rechaza el auto-reporte; un reporte de mensaje
 * guarda el id como referencia opaca (el contenido es de Messaging) junto con el extracto de
 * contexto.
 */
@Service
public class CreateReportService implements CreateReportUseCase {

  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final ServerReportRepositoryPort reports;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public CreateReportService(
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      ServerReportRepositoryPort reports,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.servers = servers;
    this.members = members;
    this.reports = reports;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public ServerReport execute(CreateReportCommand command, String requesterUsername) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actor = new Username(requesterUsername).value();
    if (!members.existsByServerIdAndUsername(server.serverId(), actor)) {
      throw new ServerAccessDeniedException(
          "Only members of server " + server.serverId() + " can report content");
    }

    String targetRef = command.targetRef();
    if (command.targetType() == ReportTargetType.MESSAGE && command.channelId() == null) {
      throw new ReportInvalidException("Message channel is required");
    }
    if (command.targetType() == ReportTargetType.USER) {
      String target = new Username(command.targetRef()).value();
      if (actor.equals(target)) {
        throw new ServerAccessDeniedException("A member cannot report themselves");
      }
      if (!members.existsByServerIdAndUsername(server.serverId(), target)) {
        throw new MemberNotFoundException(
            "User " + target + " is not a member of server " + server.serverId());
      }
      targetRef = target;
    }

    if (reports.existsPendingByServerIdAndReporterAndTarget(
        server.serverId(), actor, command.targetType(), targetRef)) {
      throw new ReportAlreadyPendingException(
          "You already have a pending report about this content");
    }

    ServerReport report =
        ServerReport.create(
            server.serverId(),
            actor,
            command.targetType(),
            targetRef,
            command.channelId(),
            command.reason(),
            command.context(),
            clock.instant());

    ServerReport saved = reports.save(report);

    // Audit log
    audit.log(
        ModerationAuditEntry.forReportCreation(
            server.serverId(),
            actor,
            ModerationAction.REPORT_CREATED,
            saved.reportId(),
            command.targetType().code(),
            targetRef,
            clock.instant()));

    return saved;
  }
}
