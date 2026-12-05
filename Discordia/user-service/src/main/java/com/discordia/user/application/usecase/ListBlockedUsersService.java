package com.discordia.user.application.usecase;

import com.discordia.user.application.port.in.ListBlockedUsersUseCase;
import com.discordia.user.application.port.out.UserBlockRepositoryPort;
import com.discordia.user.domain.model.UserBlock;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListBlockedUsersService implements ListBlockedUsersUseCase {
  private final UserBlockRepositoryPort blocks;

  @Override
  @Transactional(readOnly = true)
  public List<UserBlock> execute(Username blocker) {
    return blocks.findByBlocker(blocker);
  }
}
