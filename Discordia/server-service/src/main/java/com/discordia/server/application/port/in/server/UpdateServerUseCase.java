package com.discordia.server.application.port.in.server;

import com.discordia.server.application.command.server.UpdateServerCommand;
import com.discordia.server.domain.model.Server;

public interface UpdateServerUseCase {
  Server execute(UpdateServerCommand command);
}
