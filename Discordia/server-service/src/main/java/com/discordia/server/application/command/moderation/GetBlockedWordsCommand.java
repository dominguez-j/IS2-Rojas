package com.discordia.server.application.command.moderation;

import java.util.UUID;

/** Consulta de las palabras prohibidas de un servidor. */
public record GetBlockedWordsCommand(UUID serverId) {}
