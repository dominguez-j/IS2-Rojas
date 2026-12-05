package com.discordia.user.application.port.in;

import com.discordia.user.application.command.VerifyIdentityCommand;
import com.discordia.user.application.result.VerifiedIdentity;

public interface VerifyIdentityUseCase {
  VerifiedIdentity execute(VerifyIdentityCommand command);
}
