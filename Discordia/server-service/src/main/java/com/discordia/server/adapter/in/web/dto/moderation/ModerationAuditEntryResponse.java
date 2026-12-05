package com.discordia.server.adapter.in.web.dto.moderation;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(
    name = "ModerationAuditEntryResponse",
    description = "Entrada del registro de auditoría de moderación.")
public record ModerationAuditEntryResponse(
    @Schema(description = "Identificador estable derivado del timestamp del evento en Loki")
        Long entryId,
    @Schema(description = "Acción ejecutada", example = "channel_created") String action,
    @Schema(description = "Username de quien ejecutó la acción") String actor,
    @Schema(
            description =
                "Objetivo de la acción: username en sanciones, nombre en canales y categorías,"
                    + " o referencia opaca en reportes")
        String target,
    @Schema(description = "Nombre del rol involucrado; nulo si no aplica", nullable = true)
        String roleName,
    @Schema(description = "Momento en que se ejecutó (RFC 3339 UTC)") Instant createdAt,
    @Schema(description = "Motivo de la sanción o del reporte; nulo si no aplica", nullable = true)
        String reason,
    @Schema(description = "Reporte involucrado; nulo si no aplica", nullable = true) Long reportId,
    @Schema(description = "Canal involucrado; nulo si no aplica", nullable = true) UUID channelId,
    @Schema(description = "Categoría involucrada; nulo si no aplica", nullable = true)
        UUID categoryId,
    @Schema(description = "Mensaje involucrado; nulo si no aplica", nullable = true) UUID messageId,
    @Schema(description = "Nombre anterior del servidor; nulo si no aplica", nullable = true)
        String oldName,
    @Schema(description = "Nombre nuevo del servidor; nulo si no aplica", nullable = true)
        String newName,
    @Schema(description = "Descripción anterior del servidor; nula si no aplica", nullable = true)
        String oldDescription,
    @Schema(description = "Descripción nueva del servidor; nula si no aplica", nullable = true)
        String newDescription,
    @Schema(description = "Rol por defecto anterior; nulo si no aplica", nullable = true)
        Long oldDefaultRoleId,
    @Schema(description = "Rol por defecto nuevo; nulo si no aplica", nullable = true)
        Long newDefaultRoleId,
    @Schema(description = "Cantidad de palabras prohibidas; nula si no aplica", nullable = true)
        Integer wordsCount,
    @Schema(description = "Estado del reporte; nulo si no aplica", nullable = true)
        String reportStatus,
    @Schema(
            description = "Acciones aplicadas al resolver el reporte; nulo si no aplica",
            nullable = true)
        String actionsTaken,
    @Schema(
            description = "Username destino de una transferencia de propiedad; nulo si no aplica",
            nullable = true)
        String targetUsername) {}
