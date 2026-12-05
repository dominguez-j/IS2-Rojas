package com.discordia.server.application.port.in.role;

import com.discordia.server.application.command.role.GetRolesByServerCommand;
import com.discordia.server.application.result.role.RoleWithPermissions;
import java.util.List;

public interface GetRolesByServerUseCase {
  List<RoleWithPermissions> execute(GetRolesByServerCommand command);
}
