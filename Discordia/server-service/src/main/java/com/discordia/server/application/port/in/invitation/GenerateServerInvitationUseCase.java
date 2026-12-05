package com.discordia.server.application.port.in.invitation;

import com.discordia.server.application.command.invitation.GenerateServerInvitationCommand;
import com.discordia.server.application.result.invitation.GeneratedServerInvitation;

public interface GenerateServerInvitationUseCase {
  GeneratedServerInvitation execute(GenerateServerInvitationCommand command);
}
