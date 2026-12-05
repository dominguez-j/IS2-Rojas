package com.discordia.user.application.port.in;

import com.discordia.user.application.command.RequestPasswordRecoveryCommand;

public interface RequestPasswordRecoveryUseCase {
  void execute(RequestPasswordRecoveryCommand command);
}
