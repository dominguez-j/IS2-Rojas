package com.discordia.server.application.command.report;

import java.util.UUID;

/** Comando para resolver un reporte con acciones opcionales. */
public record ResolveReportWithActionsCommand(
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
    String kickReason) {}
