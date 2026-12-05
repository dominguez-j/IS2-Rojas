package com.discordia.user.configuration;

import com.discordia.user.application.command.CreateUserCommand;
import com.discordia.user.application.port.in.CreateUserUseCase;
import com.discordia.user.domain.model.User;
import org.springframework.transaction.annotation.Transactional;

public class TransactionalCreateUserUseCase implements CreateUserUseCase {
  private final CreateUserUseCase delegate;

  public TransactionalCreateUserUseCase(CreateUserUseCase delegate) {
    this.delegate = delegate;
  }

  @Override
  @Transactional
  public User execute(CreateUserCommand command) {
    return delegate.execute(command);
  }
}
