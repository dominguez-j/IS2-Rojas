package com.discordia.server.application.port.in.role;

import com.discordia.server.application.command.role.GetMembersByRoleCommand;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;

public interface GetMembersByRoleUseCase {
  List<ServerMember> execute(GetMembersByRoleCommand command, String requesterUsername);
}
