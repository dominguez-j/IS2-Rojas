package com.discordia.server.application.command.member;

import java.util.UUID;

/** Expulsión de un miembro: quita la membresía sin impedir volver a entrar. */
public record KickMemberCommand(
    UUID serverId, String memberUsername, String reason, Long reportId) {
  public KickMemberCommand(UUID serverId, String memberUsername) {
    this(serverId, memberUsername, null, null);
  }
}
