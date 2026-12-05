package com.discordia.user.application.usecase;

import com.discordia.user.application.port.in.BlockUserUseCase;
import com.discordia.user.application.port.out.UserBlockRepositoryPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.CannotBlockSelfException;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.UserBlock;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BlockUserService implements BlockUserUseCase {
  private final UserRepositoryPort users;
  private final UserBlockRepositoryPort blocks;

  @Override
  @Transactional
  public void execute(Username blocker, Username blocked) {
    if (blocker.equals(blocked)) {
      throw new CannotBlockSelfException("No podés bloquearte a vos mismo");
    }

    users
        .findByUsername(blocked)
        .filter(user -> user.deletedAt() == null && user.accountStatus() == AccountStatus.ACTIVE)
        .orElseThrow(() -> new UserNotFoundException("User not found"));

    if (blocks.exists(blocker, blocked)) {
      return;
    }
    blocks.save(new UserBlock(blocker, blocked, Instant.now().truncatedTo(ChronoUnit.MICROS)));
  }
}
