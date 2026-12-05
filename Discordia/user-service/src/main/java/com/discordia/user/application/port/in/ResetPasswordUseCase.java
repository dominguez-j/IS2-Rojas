package com.discordia.user.application.port.in;

import com.discordia.user.application.command.ResetPasswordCommand;

public interface ResetPasswordUseCase {
  void execute(ResetPasswordCommand command);
}
