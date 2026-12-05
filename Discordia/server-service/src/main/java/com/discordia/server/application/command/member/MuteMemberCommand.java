package com.discordia.server.application.command.member;

import java.util.UUID;

/** Silencio de un miembro: le impide enviar mensajes durante {@code durationSeconds}. */
public record MuteMemberCommand(
    UUID serverId, String memberUsername, long durationSeconds, String reason, Long reportId) {
  public MuteMemberCommand(UUID serverId, String memberUsername, long durationSeconds) {
    this(serverId, memberUsername, durationSeconds, null, null);
  }
}
