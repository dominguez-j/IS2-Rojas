package com.discordia.user.application.usecase;

import com.discordia.user.application.port.in.UnblockUserUseCase;
import com.discordia.user.application.port.out.UserBlockRepositoryPort;
import com.discordia.user.domain.model.valueObject.Username;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UnblockUserService implements UnblockUserUseCase {
  private final UserBlockRepositoryPort blocks;

  @Override
  @Transactional
  public void execute(Username blocker, Username blocked) {
    blocks.delete(blocker, blocked);
  }
}
