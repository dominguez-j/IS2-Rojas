package com.discordia.user.application.usecase;

import com.discordia.user.application.port.in.CheckDmPolicyUseCase;
import com.discordia.user.application.port.out.UserBlockRepositoryPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.DmPolicy;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.valueObject.Username;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CheckDmPolicyService implements CheckDmPolicyUseCase {
  private final UserRepositoryPort users;
  private final UserBlockRepositoryPort blocks;

  @Override
  @Transactional(readOnly = true)
  public DmPolicy execute(Username sender, Username recipient) {
    boolean recipientExists =
        users
            .findByUsername(recipient)
            .filter(
                user -> user.deletedAt() == null && user.accountStatus() == AccountStatus.ACTIVE)
            .isPresent();
    return new DmPolicy(recipientExists, blocks.existsEitherDirection(sender, recipient));
  }
}
