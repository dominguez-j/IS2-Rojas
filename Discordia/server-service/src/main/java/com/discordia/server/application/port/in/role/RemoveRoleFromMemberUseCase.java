package com.discordia.server.application.port.in.role;

import com.discordia.server.application.command.role.RemoveRoleFromMemberCommand;
import com.discordia.server.domain.model.MemberRole;

public interface RemoveRoleFromMemberUseCase {
  MemberRole execute(RemoveRoleFromMemberCommand command, String requesterUsername);
}
