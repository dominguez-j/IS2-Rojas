package com.discordia.server.application.command.report;

import com.discordia.server.domain.model.ReportTargetType;
import java.util.UUID;

/** Creación de un reporte sobre un mensaje o un usuario del servidor. */
public record CreateReportCommand(
    UUID serverId,
    ReportTargetType targetType,
    String targetRef,
    UUID channelId,
    String reason,
    String context) {
  public CreateReportCommand(
      UUID serverId, ReportTargetType targetType, String targetRef, String reason, String context) {
    this(serverId, targetType, targetRef, null, reason, context);
  }
}
