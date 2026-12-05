package com.discordia.server.application.command.moderation;

import java.util.List;
import java.util.UUID;

/** Reemplazo de la lista completa de palabras prohibidas de un servidor. */
public record UpdateBlockedWordsCommand(UUID serverId, List<String> words) {}
