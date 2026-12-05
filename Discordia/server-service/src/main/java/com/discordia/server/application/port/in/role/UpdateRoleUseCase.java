package com.discordia.server.application.port.in.role;

import com.discordia.server.application.command.role.UpdateRoleCommand;
import com.discordia.server.application.result.role.RoleWithPermissions;

public interface UpdateRoleUseCase {
  RoleWithPermissions execute(UpdateRoleCommand command, String requesterUsername);
}
