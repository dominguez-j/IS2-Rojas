package com.discordia.user.application.port.in;

import com.discordia.user.domain.model.valueObject.Username;

public interface UnblockUserUseCase {
  void execute(Username blocker, Username blocked);
}
