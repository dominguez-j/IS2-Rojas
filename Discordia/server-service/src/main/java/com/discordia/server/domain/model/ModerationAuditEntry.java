package com.discordia.server.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Entrada del registro de auditoría de moderación: una sanción o una acción sobre roles ejecutada
 * en un servidor, con quién la ejecutó, sobre qué/quien y cuándo.
 *
 * <p>Para las sanciones de miembros {@code target} es el username y {@code roleName} es nulo; para
 * las acciones sobre roles {@code roleName} lleva el nombre del rol y {@code target} es nulo salvo
 * en asignar/quitar un rol, donde ambos conviven. Las acciones sobre canales y categorías usan
 * {@code target} para el nombre visible, y los reportes usan {@code target} como referencia opaca
 * del contenido reportado. {@code entryId} queda nulo hasta que el adaptador de Loki lee el evento.
 */
public record ModerationAuditEntry(
    Long entryId,
    UUID serverId,
    String actor,
    ModerationAction action,
    String target,
    String roleName,
    Instant createdAt,
    String reason,
    Long reportId,
    // Campos para acciones de canales
    UUID channelId,
    // Campos para acciones de categorías
    UUID categoryId,
    // Campos para acciones de mensajes
    UUID messageId,
    // Campos para acciones de servidor (actualizaciones)
    String oldName,
    String newName,
    String oldDescription,
    String newDescription,
    Long oldDefaultRoleId,
    Long newDefaultRoleId,
    // Campos para palabras prohibidas
    Integer wordsCount,
    // Campos para reportes
    String reportStatus,
    String actionsTaken,
    // Campos para transferencia de propiedad
    String targetUsername) {

  /**
   * Construye una entrada nueva, todavía sin identificador. El adaptador de Loki asigna el
   * identificador a partir del timestamp del evento cuando la lee.
   */
  public ModerationAuditEntry(
      UUID serverId,
      String actor,
      ModerationAction action,
      String target,
      String roleName,
      Instant createdAt,
      String reason,
      Long reportId,
      UUID channelId,
      UUID categoryId,
      UUID messageId,
      String oldName,
      String newName,
      String oldDescription,
      String newDescription,
      Long oldDefaultRoleId,
      Long newDefaultRoleId,
      Integer wordsCount,
      String reportStatus,
      String actionsTaken,
      String targetUsername) {
    this(
        null,
        serverId,
        actor,
        action,
        target,
        roleName,
        createdAt,
        reason,
        reportId,
        channelId,
        categoryId,
        messageId,
        oldName,
        newName,
        oldDescription,
        newDescription,
        oldDefaultRoleId,
        newDefaultRoleId,
        wordsCount,
        reportStatus,
        actionsTaken,
        targetUsername);
  }

  public ModerationAuditEntry {
    Objects.requireNonNull(serverId, "serverId");
    actor = new Username(actor).value();
    target = target == null || target.isBlank() ? null : target.trim();
    roleName = roleName == null ? null : roleName.trim();
    reason = reason == null || reason.isBlank() ? null : reason.trim();
    if (reason != null && reason.length() > 280) {
      throw new IllegalArgumentException("Moderation reason cannot exceed 280 characters");
    }
    Objects.requireNonNull(action, "action");
    Objects.requireNonNull(createdAt, "createdAt");
    // Normalizar targetUsername si existe
    targetUsername = targetUsername == null ? null : new Username(targetUsername).value();
  }

  /** Sanción sobre un miembro: ban, unban, kick, mute o unmute. */
  public static ModerationAuditEntry of(
      UUID serverId, String actor, ModerationAction action, String target, Instant createdAt) {
    return of(serverId, actor, action, target, createdAt, null, null);
  }

  public static ModerationAuditEntry of(
      UUID serverId,
      String actor,
      ModerationAction action,
      String target,
      Instant createdAt,
      String reason,
      Long reportId) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        new Username(target).value(),
        null,
        createdAt,
        reason,
        reportId,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** Acción sobre un rol sin miembro objetivo: crear, actualizar o eliminar. */
  public static ModerationAuditEntry forRole(
      UUID serverId, String actor, ModerationAction action, String roleName, Instant createdAt) {
    return new ModerationAuditEntry(
        serverId, actor, action, null, roleName, createdAt, null, null, null, null, null, null,
        null, null, null, null, null, null, null, null, null);
  }

  /** Asignar o quitar un rol a un miembro. */
  public static ModerationAuditEntry forMemberRole(
      UUID serverId,
      String actor,
      ModerationAction action,
      String roleName,
      String target,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        new Username(target).value(),
        roleName,
        createdAt,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** Actualización de servidor. */
  public static ModerationAuditEntry forServerUpdate(
      UUID serverId,
      String actor,
      ModerationAction action,
      String oldName,
      String newName,
      String oldDescription,
      String newDescription,
      Long oldDefaultRoleId,
      Long newDefaultRoleId,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        null,
        null,
        createdAt,
        null,
        null,
        null,
        null,
        null,
        oldName,
        newName,
        oldDescription,
        newDescription,
        oldDefaultRoleId,
        newDefaultRoleId,
        null,
        null,
        null,
        null);
  }

  /** Actualización de palabras prohibidas. */
  public static ModerationAuditEntry forBlockedWordsUpdate(
      UUID serverId, String actor, ModerationAction action, Integer wordsCount, Instant createdAt) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        null,
        null,
        createdAt,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        wordsCount,
        null,
        null,
        null);
  }

  /** Resolución de reporte. */
  public static ModerationAuditEntry forReportResolution(
      UUID serverId,
      String actor,
      ModerationAction action,
      Long reportId,
      String reportStatus,
      String actionsTaken,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        null,
        null,
        createdAt,
        null,
        reportId,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        reportStatus,
        actionsTaken,
        null);
  }

  /** Resolución de reporte con detalles de mensaje. */
  public static ModerationAuditEntry forReportResolutionWithMessage(
      UUID serverId,
      String actor,
      ModerationAction action,
      Long reportId,
      String reportStatus,
      String actionsTaken,
      UUID channelId,
      UUID messageId,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        null,
        null,
        createdAt,
        null,
        reportId,
        channelId,
        null,
        messageId,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        reportStatus,
        actionsTaken,
        null);
  }

  /** Creación de reporte. */
  public static ModerationAuditEntry forReportCreation(
      UUID serverId,
      String actor,
      ModerationAction action,
      Long reportId,
      String targetType,
      String targetRef,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId, actor, action, targetRef, null, createdAt, null, reportId, null, null, null, null,
        null, null, null, null, null, null, null, null, null);
  }

  /** Transferencia de propiedad. */
  public static ModerationAuditEntry forOwnershipTransfer(
      UUID serverId,
      String actor,
      ModerationAction action,
      String targetUsername,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        null,
        null,
        createdAt,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        targetUsername);
  }

  /** Acción de canal. */
  public static ModerationAuditEntry forChannelAction(
      UUID serverId,
      String actor,
      ModerationAction action,
      UUID channelId,
      String channelName,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        channelName,
        null,
        createdAt,
        null,
        null,
        channelId,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** Eliminación de mensaje. */
  public static ModerationAuditEntry forMessageDeletion(
      UUID serverId,
      String actor,
      ModerationAction action,
      UUID channelId,
      UUID messageId,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId, actor, action, null, null, createdAt, null, null, channelId, null, messageId,
        null, null, null, null, null, null, null, null, null, null);
  }

  /** Sobrescritura de permisos de un rol en un canal. */
  public static ModerationAuditEntry forChannelPermissionsOverride(
      UUID serverId,
      String actor,
      ModerationAction action,
      UUID channelId,
      String channelName,
      String roleName,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        channelName,
        roleName,
        createdAt,
        null,
        null,
        channelId,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** Acción de invitación. */
  public static ModerationAuditEntry forInvitationAction(
      UUID serverId, String actor, ModerationAction action, Instant createdAt) {
    return new ModerationAuditEntry(
        serverId, actor, action, null, null, createdAt, null, null, null, null, null, null, null,
        null, null, null, null, null, null, null, null);
  }

  /** Acción de emoji (el nombre va en {@code target}). */
  public static ModerationAuditEntry forEmojiAction(
      UUID serverId, String actor, ModerationAction action, String emojiName, Instant createdAt) {
    return new ModerationAuditEntry(
        serverId, actor, action, emojiName, null, createdAt, null, null, null, null, null, null,
        null, null, null, null, null, null, null, null, null);
  }

  /** Cambio o baja del ícono del servidor; no lleva objetivo. */
  public static ModerationAuditEntry forServerIconAction(
      UUID serverId, String actor, ModerationAction action, Instant createdAt) {
    return forInvitationAction(serverId, actor, action, createdAt);
  }

  /** Acción de categoría. */
  public static ModerationAuditEntry forCategoryAction(
      UUID serverId,
      String actor,
      ModerationAction action,
      UUID categoryId,
      String categoryName,
      Instant createdAt) {
    return new ModerationAuditEntry(
        serverId,
        actor,
        action,
        categoryName,
        null,
        createdAt,
        null,
        null,
        null,
        categoryId,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }
}
