package com.discordia.server.application.port.in.role;

import com.discordia.server.application.command.role.DeleteRoleCommand;
import com.discordia.server.domain.model.Role;

public interface DeleteRoleUseCase {
  Role execute(DeleteRoleCommand command, String requesterUsername);
}
