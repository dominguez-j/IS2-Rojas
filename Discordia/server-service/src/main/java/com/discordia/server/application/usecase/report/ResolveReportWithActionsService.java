package com.discordia.server.application.usecase.report;

import com.discordia.server.application.command.member.KickMemberCommand;
import com.discordia.server.application.command.report.ResolveReportWithActionsCommand;
import com.discordia.server.application.port.in.member.BanMemberUseCase;
import com.discordia.server.application.port.in.member.KickMemberUseCase;
import com.discordia.server.application.port.in.member.MuteMemberUseCase;
import com.discordia.server.application.port.in.report.ResolveReportWithActionsUseCase;
import com.discordia.server.application.port.out.MessageDeletionPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.report.MessageDeletionFailedException;
import com.discordia.server.domain.exception.report.ReportNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resuelve un reporte con acciones opcionales: borrar mensaje, silenciar, banear o expulsar
 * usuario. Exige {@code manage_reports} (o ser propietario).
 */
@Service
@RequiredArgsConstructor
public class ResolveReportWithActionsService implements ResolveReportWithActionsUseCase {

  private final ServerReportRepositoryPort reports;
  private final ServerPermissionVerifier permissionVerifier;
  private final MuteMemberUseCase muteMemberUseCase;
  private final BanMemberUseCase banMemberUseCase;
  private final KickMemberUseCase kickMemberUseCase;
  private final MessageDeletionPort messageDeletionPort;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  @Override
  @Transactional
  public ServerReport execute(ResolveReportWithActionsCommand command, String requesterUsername) {
    // 1. Validar permisos
    permissionVerifier.require(command.serverId(), requesterUsername, Permission.MANAGE_REPORTS);

    // 2. Obtener reporte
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

    Instant now = clock.instant();

    // 3. Aplicar acciones opcionales una sola vez para todo el caso agrupado
    String actionTaken = applyActions(report, command, requesterUsername, now);
    String actionsTakenStr = actionTaken.length() > 0 ? actionTaken : "none";

    // 4. Marcar todos los reportes del mismo target como resueltos/descartados
    ReportStatus status = ReportStatus.fromCode(command.status());
    String actionDetails = buildActionDetails(command);
    ServerReport resolvedReport =
        report
            .withStatus(status)
            .withResolution(requesterUsername, now, actionTaken, actionDetails);
    for (ServerReport groupedReport :
        reports.findByServerIdAndTarget(
            command.serverId(), report.targetType(), report.targetRef())) {
      if (!groupedReport.reportId().equals(report.reportId())
          && groupedReport.status() == ReportStatus.PENDING) {
        reports.save(
            groupedReport
                .withStatus(status)
                .withResolution(requesterUsername, now, actionTaken, actionDetails));
      }
    }

    UUID auditMessageId = parseUuid(command.messageId());
    UUID auditChannelId =
        report.messageChannelId() != null
            ? report.messageChannelId()
            : parseUuid(command.channelId());

    // El borrado de mensaje se audita desde el evento de Messaging Service, no acá: logging
    // directo duplicaría la entrada cada vez que el reporte incluye deleteMessage.

    // Audit log: resolución del reporte.
    audit.log(
        ModerationAuditEntry.forReportResolutionWithMessage(
            report.serverId(),
            requesterUsername,
            ModerationAction.REPORT_RESOLVED_WITH_ACTIONS,
            report.reportId(),
            status.code(),
            actionsTakenStr,
            auditChannelId,
            auditMessageId,
            now));

    return reports.save(resolvedReport);
  }

  private String buildActionDetails(ResolveReportWithActionsCommand command) {
    StringBuilder details = new StringBuilder();
    if (command.deleteMessage()) {
      details.append("deleted_message");
      if (command.channelId() != null && !command.channelId().isEmpty()) {
        details.append(":channel=").append(command.channelId());
      }
      if (command.messageId() != null && !command.messageId().isEmpty()) {
        details.append(":message=").append(command.messageId());
      }
    }
    if (command.muteUser()) {
      if (details.length() > 0) details.append(",");
      details.append("muted_user:duration=").append(command.muteDurationSeconds()).append("s");
    }
    if (command.banUser()) {
      if (details.length() > 0) details.append(",");
      details.append("banned_user");
      if (command.banReason() != null && !command.banReason().isEmpty()) {
        details.append(":reason=").append(command.banReason());
      }
    }
    if (command.kickUser()) {
      if (details.length() > 0) details.append(",");
      details.append("kicked_user");
      if (command.kickReason() != null && !command.kickReason().isEmpty()) {
        details.append(":reason=").append(command.kickReason());
      }
    }
    return toJsonString(details.length() > 0 ? details.toString() : "none");
  }

  private UUID parseUuid(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  private String toJsonString(String value) {
    return "\""
        + value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\b", "\\b")
            .replace("\f", "\\f")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
        + "\"";
  }

  /**
   * Aplica las acciones pedidas y devuelve cuáles se tomaron, siempre en el mismo orden.
   *
   * <p>El borrado del mensaje es una llamada a Messaging que no se puede deshacer, así que va al
   * final. Antes se valida el mensaje a borrar y se aplican el silencio, el baneo o la expulsión:
   * viven en la transacción de este caso de uso (sus eventos salen por el outbox y la auditoría se
   * escribe recién después del commit), así que si cualquiera de ellas falla, o si Messaging no
   * confirma el borrado, se revierten y el reporte queda pendiente sin efectos a medias.
   *
   * <p>Queda una ventana: que Messaging borre el mensaje y después falle el commit. El reporte
   * sigue pendiente y reintentarlo es seguro, porque Messaging confirma el borrado de un mensaje
   * que ya estaba borrado.
   */
  private String applyActions(
      ServerReport report,
      ResolveReportWithActionsCommand command,
      String requesterUsername,
      Instant now) {
    MessageToDelete toDelete = resolveMessageToDelete(report, command);

    // Accion: Silenciar usuario (reportes de usuario, o de mensaje indicando al autor)
    boolean muted = false;
    if (command.muteUser()
        && command.muteDurationSeconds() != null
        && (report.targetType() == ReportTargetType.USER || command.targetUsername() != null)) {
      String targetUsername =
          report.targetType() == ReportTargetType.USER
              ? report.targetRef()
              : command.targetUsername();
      muteMemberUseCase.execute(
          new com.discordia.server.application.command.member.MuteMemberCommand(
              report.serverId(),
              targetUsername,
              command.muteDurationSeconds(),
              command.muteReason(),
              report.reportId()),
          requesterUsername);
      muted = true;
    }

    // Accion: Banear usuario (solo para reportes de usuario)
    boolean banned = false;
    if (command.banUser() && report.targetType() == ReportTargetType.USER) {
      banMemberUseCase.execute(
          new com.discordia.server.application.command.member.BanMemberCommand(
              report.serverId(), report.targetRef(), command.banReason(), report.reportId()),
          requesterUsername);
      banned = true;
    }

    // Accion: Expulsar usuario (solo para reportes de usuario)
    boolean kicked = false;
    if (command.kickUser() && report.targetType() == ReportTargetType.USER) {
      kickMemberUseCase.execute(
          new KickMemberCommand(
              report.serverId(), report.targetRef(), command.kickReason(), report.reportId()),
          requesterUsername);
      kicked = true;
    }

    // Accion: Borrar mensaje, la ultima porque no se puede deshacer.
    if (toDelete != null
        && !messageDeletionPort.deleteMessage(
            toDelete.messageId(), toDelete.channelId(), requesterUsername)) {
      throw new MessageDeletionFailedException(
          "Messaging Service did not confirm the message deletion");
    }

    List<String> taken = new ArrayList<>();
    if (toDelete != null) taken.add("message_deleted");
    if (muted) taken.add("user_muted");
    if (banned) taken.add("user_banned");
    if (kicked) taken.add("user_kicked");
    return taken.isEmpty() ? "none" : String.join(",", taken);
  }

  /** Mensaje a borrar y su canal. */
  private record MessageToDelete(UUID messageId, UUID channelId) {}

  /**
   * Resuelve qué mensaje borrar, o {@code null} si no se pidió borrar. Un id inválido falla acá,
   * antes de aplicar cualquier otra acción.
   */
  private MessageToDelete resolveMessageToDelete(
      ServerReport report, ResolveReportWithActionsCommand command) {
    if (!command.deleteMessage() || report.targetType() != ReportTargetType.MESSAGE) {
      return null;
    }
    try {
      UUID channelId = report.messageChannelId();
      if (channelId == null && command.channelId() != null && !command.channelId().isEmpty()) {
        channelId = UUID.fromString(command.channelId());
      }
      UUID messageId =
          command.messageId() != null && !command.messageId().isEmpty()
              ? UUID.fromString(command.messageId())
              // Fallback: el targetRef del reporte es el id del mensaje reportado.
              : UUID.fromString(report.targetRef());
      return new MessageToDelete(messageId, channelId);
    } catch (IllegalArgumentException e) {
      throw new MessageDeletionFailedException("The reported message id is invalid");
    }
  }
}
