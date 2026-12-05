package com.discordia.user.application.port.in;

import com.discordia.user.domain.model.UserBlock;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.List;

public interface ListBlockedUsersUseCase {
  List<UserBlock> execute(Username blocker);
}
