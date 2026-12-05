package com.discordia.user.application.port.in;

import com.discordia.user.application.command.GetUsersByIdsCommand;
import com.discordia.user.domain.model.User;
import java.util.List;

public interface GetUsersByIdsUseCase {
  List<User> execute(GetUsersByIdsCommand command);
}
