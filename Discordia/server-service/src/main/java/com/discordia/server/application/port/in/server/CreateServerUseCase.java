package com.discordia.server.application.port.in.server;

import com.discordia.server.application.command.server.CreateServerCommand;
import com.discordia.server.domain.model.Server;

public interface CreateServerUseCase {
  Server execute(CreateServerCommand command);
}
