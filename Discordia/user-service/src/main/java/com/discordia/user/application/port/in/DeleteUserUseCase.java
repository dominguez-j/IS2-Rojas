package com.discordia.user.application.port.in;

import com.discordia.user.application.command.DeleteUserCommand;

public interface DeleteUserUseCase {
  void execute(DeleteUserCommand command);
}
