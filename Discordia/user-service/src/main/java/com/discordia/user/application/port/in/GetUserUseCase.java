package com.discordia.user.application.port.in;

import com.discordia.user.application.command.GetUserCommand;
import com.discordia.user.domain.model.User;

public interface GetUserUseCase {
  User execute(GetUserCommand command);
}
