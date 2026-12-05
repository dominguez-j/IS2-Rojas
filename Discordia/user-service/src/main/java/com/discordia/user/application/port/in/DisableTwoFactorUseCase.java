package com.discordia.user.application.port.in;

import com.discordia.user.application.command.TwoFactorPasswordCommand;

public interface DisableTwoFactorUseCase {
  void execute(TwoFactorPasswordCommand command);
}
