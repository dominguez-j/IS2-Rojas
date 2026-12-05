package com.discordia.server.application.port.in.role;

import com.discordia.server.application.command.role.CreateRoleCommand;
import com.discordia.server.application.result.role.RoleWithPermissions;

public interface CreateRoleUseCase {
  RoleWithPermissions execute(CreateRoleCommand command, String requesterUsername);
}
