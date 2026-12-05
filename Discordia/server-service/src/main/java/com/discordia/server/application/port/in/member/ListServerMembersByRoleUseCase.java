package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.ListServerMembersByRoleCommand;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;

public interface ListServerMembersByRoleUseCase {
  List<ServerMember> execute(ListServerMembersByRoleCommand command);
}
