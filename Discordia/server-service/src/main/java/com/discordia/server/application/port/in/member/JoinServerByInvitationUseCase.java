package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.JoinServerByInvitationCommand;
import com.discordia.server.application.result.member.JoinedServerMember;

public interface JoinServerByInvitationUseCase {
  JoinedServerMember execute(JoinServerByInvitationCommand command);
}
