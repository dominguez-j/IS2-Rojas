package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.UnbanMemberCommand;

public interface UnbanMemberUseCase {
  void execute(UnbanMemberCommand command, String requesterUsername);
}
