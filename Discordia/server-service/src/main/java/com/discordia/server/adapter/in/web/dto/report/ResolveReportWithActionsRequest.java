package com.discordia.server.adapter.in.web.dto.report;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request para resolver un reporte con acciones opcionales (borrar mensaje, silenciar, banear,
 * expulsar usuario).
 */
public record ResolveReportWithActionsRequest(
    @NotNull
        @Pattern(
            regexp = "resolved|dismissed",
            message = "Status must be 'resolved' or 'dismissed'")
        String status,
    boolean deleteMessage,
    @Size(max = 36, message = "Channel ID cannot exceed 36 characters") String channelId,
    @Size(max = 36, message = "Message ID cannot exceed 36 characters") String messageId,
    @Size(max = 22, message = "Target username cannot exceed 22 characters") String targetUsername,
    boolean muteUser,
    @Min(value = 60, message = "Mute duration must be at least 60 seconds")
        @Max(value = 2592000, message = "Mute duration cannot exceed 30 days (2592000 seconds)")
        Integer muteDurationSeconds,
    @Size(max = 280, message = "Mute reason cannot exceed 280 characters") String muteReason,
    boolean banUser,
    @Size(max = 280, message = "Ban reason cannot exceed 280 characters") String banReason,
    boolean kickUser,
    @Size(max = 280, message = "Kick reason cannot exceed 280 characters") String kickReason) {}
