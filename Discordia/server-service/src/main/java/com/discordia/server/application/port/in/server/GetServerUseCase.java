package com.discordia.server.application.port.in.server;

import com.discordia.server.application.command.server.GetServerCommand;
import com.discordia.server.domain.model.Server;

public interface GetServerUseCase {
  Server execute(GetServerCommand command);
}
