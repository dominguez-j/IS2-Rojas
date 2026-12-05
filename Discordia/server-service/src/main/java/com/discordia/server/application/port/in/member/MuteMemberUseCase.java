package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.MuteMemberCommand;
import com.discordia.server.domain.model.ServerMute;

public interface MuteMemberUseCase {
  ServerMute execute(MuteMemberCommand command, String requesterUsername);
}
