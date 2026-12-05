package com.discordia.server.application.port.in.invitation;

import com.discordia.server.application.command.invitation.ListActiveServerInvitationsCommand;
import com.discordia.server.domain.model.ServerInvitation;
import java.util.List;

public interface ListActiveServerInvitationsUseCase {
  List<ServerInvitation> execute(ListActiveServerInvitationsCommand command);
}
