package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.ListMutedMembersCommand;
import com.discordia.server.domain.model.ServerMute;
import java.util.List;

public interface ListMutedMembersUseCase {
  List<ServerMute> execute(ListMutedMembersCommand command, String requesterUsername);
}
