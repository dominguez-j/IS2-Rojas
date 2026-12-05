package com.discordia.user.application.port.in;

import com.discordia.user.application.command.VerifyTwoFactorCommand;
import com.discordia.user.application.result.TwoFactorVerification;

public interface VerifyTwoFactorUseCase {
  TwoFactorVerification execute(VerifyTwoFactorCommand command);
}
