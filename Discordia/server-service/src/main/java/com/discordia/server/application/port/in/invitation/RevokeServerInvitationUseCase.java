package com.discordia.server.application.port.in.invitation;

import com.discordia.server.application.command.invitation.RevokeServerInvitationCommand;

public interface RevokeServerInvitationUseCase {
  void execute(RevokeServerInvitationCommand command);
}
