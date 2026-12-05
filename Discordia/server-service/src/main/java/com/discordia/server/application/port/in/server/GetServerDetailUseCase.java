package com.discordia.server.application.port.in.server;

import com.discordia.server.application.command.server.GetServerDetailCommand;
import com.discordia.server.application.result.server.ServerWithPermissions;

public interface GetServerDetailUseCase {
  ServerWithPermissions execute(GetServerDetailCommand command);
}
