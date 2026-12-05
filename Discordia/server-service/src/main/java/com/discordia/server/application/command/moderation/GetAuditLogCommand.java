package com.discordia.server.application.command.moderation;

import java.util.UUID;

/**
 * Pide una página del registro de auditoría, de más reciente a más vieja.
 *
 * @param before cursor: solo entradas con {@code entryId} menor a este; nulo para la primera
 *     página. Para pedir la siguiente se pasa el {@code entryId} de la última entrada recibida.
 * @param limit cantidad máxima de entradas de la página
 */
public record GetAuditLogCommand(UUID serverId, Long before, int limit) {}
