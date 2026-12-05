package com.discordia.user.application.port.in;

import com.discordia.user.application.command.TwoFactorPasswordCommand;
import com.discordia.user.application.result.RecoveryCodes;

public interface RegenerateRecoveryCodesUseCase {
  RecoveryCodes execute(TwoFactorPasswordCommand command);
}
