package com.discordia.server.application.command.member;

import java.util.UUID;

/** Levanta el silencio de un miembro antes de que venza. */
public record UnmuteMemberCommand(UUID serverId, String memberUsername) {}
