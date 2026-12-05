package com.discordia.user.application.port.in;

import com.discordia.user.application.command.UpdateUserCommand;
import com.discordia.user.domain.model.User;

public interface UpdateUserUseCase {
  User execute(UpdateUserCommand command);
}
