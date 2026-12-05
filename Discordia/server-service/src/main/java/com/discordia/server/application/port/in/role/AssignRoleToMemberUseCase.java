package com.discordia.server.application.port.in.role;

import com.discordia.server.application.command.role.AssignRoleToMemberCommand;
import com.discordia.server.domain.model.MemberRole;

public interface AssignRoleToMemberUseCase {
  MemberRole execute(AssignRoleToMemberCommand command, String requesterUsername);
}
