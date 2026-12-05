package com.discordia.server.application.command.member;

import java.util.UUID;

/** Ban de un miembro: quita la membresía y bloquea el reingreso por invitación. */
public record BanMemberCommand(UUID serverId, String memberUsername, String reason, Long reportId) {
  public BanMemberCommand(UUID serverId, String memberUsername) {
    this(serverId, memberUsername, null, null);
  }
}
