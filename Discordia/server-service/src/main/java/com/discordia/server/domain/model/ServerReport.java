package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.report.ReportInvalidException;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Reporte de moderación: un miembro señala un mensaje o un usuario de un servidor para que los
 * moderadores lo revisen.
 *
 * <p>Para reportes de mensaje {@code targetRef} es el id del mensaje (recurso de Messaging, se
 * guarda como referencia opaca) y {@code context} lleva un extracto y el autor para que el
 * moderador vea de qué se trata sin otra llamada. Para reportes de usuario {@code targetRef} es el
 * username canónico. {@code reportId} es nulo al crearse y lo asigna la base.
 */
public record ServerReport(
    Long reportId,
    UUID serverId,
    String reporter,
    ReportTargetType targetType,
    String targetRef,
    UUID messageChannelId,
    String reason,
    String context,
    ReportStatus status,
    Instant createdAt,
    String resolvedBy,
    Instant resolvedAt,
    String actionTaken,
    String actionDetails) {

  private static final int MAX_REASON_LENGTH = 512;
  private static final int MAX_CONTEXT_LENGTH = 280;
  private static final Set<String> VALID_ACTIONS =
      Set.of("message_deleted", "user_muted", "user_banned", "user_kicked");

  public ServerReport {
    Objects.requireNonNull(serverId, "serverId");
    reporter = new Username(reporter).value();
    Objects.requireNonNull(targetType, "targetType");
    if (targetType == ReportTargetType.USER && messageChannelId != null) {
      throw new ReportInvalidException("Message channel is only valid for message reports");
    }

    if (targetType == ReportTargetType.USER) {
      targetRef = new Username(targetRef).value();
    } else {
      targetRef = targetRef == null ? null : targetRef.trim();
      if (targetRef == null || targetRef.isEmpty()) {
        throw new ReportInvalidException("Message target is required");
      }
      if (targetRef.length() > 255) {
        throw new ReportInvalidException("Message target is too long");
      }
    }

    reason = reason == null ? null : reason.trim();
    if (reason == null || reason.isEmpty() || reason.length() > MAX_REASON_LENGTH) {
      throw new ReportInvalidException(
          "Report reason must be between 1 and " + MAX_REASON_LENGTH + " characters");
    }

    context = context == null || context.isBlank() ? null : context.trim();
    if (context != null && context.length() > MAX_CONTEXT_LENGTH) {
      throw new ReportInvalidException(
          "Report context cannot exceed " + MAX_CONTEXT_LENGTH + " characters");
    }

    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(createdAt, "createdAt");

    // Validar resolvedBy si esta presente
    if (resolvedBy != null) {
      resolvedBy = new Username(resolvedBy).value();
    }

    // Validar actionTaken si esta presente
    if (actionTaken != null && !actionTaken.isEmpty()) {
      boolean invalid =
          !actionTaken.equals("none")
              && java.util.Arrays.stream(actionTaken.split(",", -1))
                  .anyMatch(action -> !VALID_ACTIONS.contains(action));
      if (invalid) {
        throw new IllegalArgumentException("Invalid action taken: " + actionTaken);
      }
    }
  }

  /** Devuelve el mismo reporte con el estado reemplazado (resuelto o descartado). */
  public ServerReport withStatus(ReportStatus newStatus) {
    Objects.requireNonNull(newStatus, "status");
    return new ServerReport(
        reportId,
        serverId,
        reporter,
        targetType,
        targetRef,
        messageChannelId,
        reason,
        context,
        newStatus,
        createdAt,
        resolvedBy,
        resolvedAt,
        actionTaken,
        actionDetails);
  }

  /** Devuelve el reporte con campos de resolucion actualizados. */
  public ServerReport withResolution(
      String resolvedBy, Instant resolvedAt, String actionTaken, String actionDetails) {
    return new ServerReport(
        reportId,
        serverId,
        reporter,
        targetType,
        targetRef,
        messageChannelId,
        reason,
        context,
        status,
        createdAt,
        resolvedBy,
        resolvedAt,
        actionTaken,
        actionDetails);
  }

  /** Crea un reporte pendiente. */
  public static ServerReport create(
      UUID serverId,
      String reporter,
      ReportTargetType targetType,
      String targetRef,
      UUID messageChannelId,
      String reason,
      String context,
      Instant createdAt) {
    return new ServerReport(
        null,
        serverId,
        reporter,
        targetType,
        targetRef,
        messageChannelId,
        reason,
        context,
        ReportStatus.PENDING,
        createdAt,
        null,
        null,
        null,
        null);
  }

  public static ServerReport create(
      UUID serverId,
      String reporter,
      ReportTargetType targetType,
      String targetRef,
      String reason,
      String context,
      Instant createdAt) {
    return create(serverId, reporter, targetType, targetRef, null, reason, context, createdAt);
  }
}
