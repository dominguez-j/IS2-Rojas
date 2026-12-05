package com.discordia.user.application.port.in;

import com.discordia.user.application.command.ConfirmTwoFactorCommand;
import com.discordia.user.application.result.RecoveryCodes;

public interface ConfirmTwoFactorUseCase {
  RecoveryCodes execute(ConfirmTwoFactorCommand command);
}
