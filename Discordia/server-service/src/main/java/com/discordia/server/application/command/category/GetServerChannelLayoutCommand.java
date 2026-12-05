package com.discordia.server.application.command.category;

import java.util.UUID;

/**
 * Comando del layout de canales agrupado. Además del servidor lleva el usuario que pide el layout,
 * porque el resultado se filtra por su permiso de ver canales en cada canal.
 */
public record GetServerChannelLayoutCommand(UUID serverId, String username) {}
