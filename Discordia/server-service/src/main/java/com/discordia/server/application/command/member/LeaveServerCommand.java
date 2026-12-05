package com.discordia.server.application.command.member;

import java.util.UUID;

/** Salida voluntaria del usuario autenticado de un servidor. */
public record LeaveServerCommand(UUID serverId, String username) {}
