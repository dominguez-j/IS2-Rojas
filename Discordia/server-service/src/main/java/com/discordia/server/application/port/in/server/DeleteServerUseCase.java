package com.discordia.server.application.port.in.server;

import com.discordia.server.application.command.server.DeleteServerCommand;

public interface DeleteServerUseCase {
  void execute(DeleteServerCommand command);
}
