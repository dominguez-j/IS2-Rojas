package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.BanMemberCommand;

public interface BanMemberUseCase {
  void execute(BanMemberCommand command, String requesterUsername);
}
