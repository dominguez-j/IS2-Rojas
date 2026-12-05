package com.discordia.user.application.port.in;

import com.discordia.user.application.command.CreateUserCommand;
import com.discordia.user.domain.model.User;

public interface CreateUserUseCase {
  User execute(CreateUserCommand command);
}
