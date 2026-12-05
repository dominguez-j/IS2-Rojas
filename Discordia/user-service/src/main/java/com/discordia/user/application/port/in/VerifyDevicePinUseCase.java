package com.discordia.user.application.port.in;

import com.discordia.user.application.command.VerifyDevicePinCommand;
import com.discordia.user.application.result.VerifiedIdentity;

public interface VerifyDevicePinUseCase {
  VerifiedIdentity execute(VerifyDevicePinCommand command);
}
