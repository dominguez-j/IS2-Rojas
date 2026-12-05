package com.discordia.user.application.port.in;

import com.discordia.user.application.command.FederatedLoginCommand;
import com.discordia.user.application.result.VerifiedIdentity;

public interface FederatedLoginUseCase {
  VerifiedIdentity execute(FederatedLoginCommand command);
}
