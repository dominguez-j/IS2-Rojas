package com.discordia.server.application.port.in.icon;

import com.discordia.server.application.command.icon.ApplyServerIconValidationCommand;

public interface ApplyServerIconValidationUseCase {
  void execute(ApplyServerIconValidationCommand command);
}
