package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.KickMemberCommand;

public interface KickMemberUseCase {
  void execute(KickMemberCommand command, String requesterUsername);
}
