package com.discordia.user.configuration;

import com.discordia.user.application.command.FederatedLoginCommand;
import com.discordia.user.application.port.in.FederatedLoginUseCase;
import com.discordia.user.application.result.VerifiedIdentity;
import org.springframework.transaction.annotation.Transactional;

public class TransactionalFederatedLoginUseCase implements FederatedLoginUseCase {

  private final FederatedLoginUseCase delegate;

  public TransactionalFederatedLoginUseCase(FederatedLoginUseCase delegate) {
    this.delegate = delegate;
  }

  @Override
  @Transactional
  public VerifiedIdentity execute(FederatedLoginCommand command) {
    return delegate.execute(command);
  }
}
