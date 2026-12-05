package com.discordia.server.application.port.in.server;

import com.discordia.server.application.command.server.ListServersByUserCommand;
import com.discordia.server.domain.model.Server;
import java.util.List;

public interface ListServersByUserUseCase {
  List<Server> execute(ListServersByUserCommand command);
}
