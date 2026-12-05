package com.discordia.server.application.command.member;

import java.util.UUID;

/** Consulta de los bans vigentes de un servidor. */
public record ListServerBansCommand(UUID serverId) {}
