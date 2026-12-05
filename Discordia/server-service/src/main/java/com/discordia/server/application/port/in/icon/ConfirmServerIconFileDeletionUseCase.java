package com.discordia.server.application.port.in.icon;

import com.discordia.server.application.command.icon.ConfirmServerIconFileDeletionCommand;

public interface ConfirmServerIconFileDeletionUseCase {
  void execute(ConfirmServerIconFileDeletionCommand command);
}
