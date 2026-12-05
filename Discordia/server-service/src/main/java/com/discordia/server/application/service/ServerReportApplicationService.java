package com.discordia.server.application.service;

import com.discordia.server.application.command.report.CreateReportCommand;
import com.discordia.server.application.command.report.ListServerReportsCommand;
import com.discordia.server.application.command.report.ListServerReportsGroupedCommand;
import com.discordia.server.application.command.report.ResolveReportCommand;
import com.discordia.server.application.command.report.ResolveReportWithActionsCommand;
import com.discordia.server.application.port.in.report.CreateReportUseCase;
import com.discordia.server.application.port.in.report.ListServerReportsGroupedUseCase;
import com.discordia.server.application.port.in.report.ListServerReportsUseCase;
import com.discordia.server.application.port.in.report.ResolveReportUseCase;
import com.discordia.server.application.port.in.report.ResolveReportWithActionsUseCase;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import com.discordia.server.domain.model.ServerReportGroup;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Frontera transaccional de los reportes de moderación. */
@Service
public class ServerReportApplicationService {

  private final CreateReportUseCase createReportUseCase;
  private final ListServerReportsUseCase listServerReportsUseCase;
  private final ListServerReportsGroupedUseCase listServerReportsGroupedUseCase;
  private final ResolveReportUseCase resolveReportUseCase;
  private final ResolveReportWithActionsUseCase resolveReportWithActionsUseCase;

  public ServerReportApplicationService(
      CreateReportUseCase createReportUseCase,
      ListServerReportsUseCase listServerReportsUseCase,
      ListServerReportsGroupedUseCase listServerReportsGroupedUseCase,
      ResolveReportUseCase resolveReportUseCase,
      ResolveReportWithActionsUseCase resolveReportWithActionsUseCase) {
    this.createReportUseCase = createReportUseCase;
    this.listServerReportsUseCase = listServerReportsUseCase;
    this.listServerReportsGroupedUseCase = listServerReportsGroupedUseCase;
    this.resolveReportUseCase = resolveReportUseCase;
    this.resolveReportWithActionsUseCase = resolveReportWithActionsUseCase;
  }

  @Transactional
  public ServerReport createReport(
      UUID serverId,
      ReportTargetType targetType,
      String targetRef,
      UUID channelId,
      String reason,
      String context,
      String requesterUsername) {
    return createReportUseCase.execute(
        new CreateReportCommand(serverId, targetType, targetRef, channelId, reason, context),
        requesterUsername);
  }

  public ServerReport createReport(
      UUID serverId,
      ReportTargetType targetType,
      String targetRef,
      String reason,
      String context,
      String requesterUsername) {
    return createReport(serverId, targetType, targetRef, null, reason, context, requesterUsername);
  }

  @Transactional(readOnly = true)
  public List<ServerReport> listReports(
      UUID serverId, ReportStatus status, String requesterUsername) {
    return listServerReportsUseCase.execute(
        new ListServerReportsCommand(serverId, status), requesterUsername);
  }

  @Transactional(readOnly = true)
  public List<ServerReportGroup> listReportsGrouped(
      UUID serverId, ReportStatus status, String requesterUsername) {
    return listServerReportsGroupedUseCase.execute(
        new ListServerReportsGroupedCommand(serverId, status), requesterUsername);
  }

  @Transactional
  public ServerReport resolveReport(
      UUID serverId, Long reportId, ReportStatus status, String requesterUsername) {
    return resolveReportUseCase.execute(
        new ResolveReportCommand(serverId, reportId, status), requesterUsername);
  }

  @Transactional
  public ServerReport resolveReportWithActions(
      UUID serverId,
      Long reportId,
      String status,
      boolean deleteMessage,
      String channelId,
      String messageId,
      String targetUsername,
      boolean muteUser,
      Integer muteDurationSeconds,
      String muteReason,
      boolean banUser,
      String banReason,
      boolean kickUser,
      String kickReason,
      String requesterUsername) {
    return resolveReportWithActionsUseCase.execute(
        new ResolveReportWithActionsCommand(
            serverId,
            reportId,
            status,
            deleteMessage,
            channelId,
            messageId,
            targetUsername,
            muteUser,
            muteDurationSeconds,
            muteReason,
            banUser,
            banReason,
            kickUser,
            kickReason),
        requesterUsername);
  }
}
