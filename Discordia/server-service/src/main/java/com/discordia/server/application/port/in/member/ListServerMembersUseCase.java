package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.ListServerMembersCommand;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;

public interface ListServerMembersUseCase {
  List<ServerMember> execute(ListServerMembersCommand command);
}
