package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.UnmuteMemberCommand;

public interface UnmuteMemberUseCase {
  void execute(UnmuteMemberCommand command, String requesterUsername);
}
