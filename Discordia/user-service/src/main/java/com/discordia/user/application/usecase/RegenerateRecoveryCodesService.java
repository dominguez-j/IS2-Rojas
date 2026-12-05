package com.discordia.user.application.usecase;

import com.discordia.user.application.command.TwoFactorPasswordCommand;
import com.discordia.user.application.port.in.RegenerateRecoveryCodesUseCase;
import com.discordia.user.application.result.RecoveryCodes;
import com.discordia.user.application.service.TwoFactorAccounts;
import com.discordia.user.domain.model.User;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RegenerateRecoveryCodesService implements RegenerateRecoveryCodesUseCase {
  private final TwoFactorAccounts accounts;
  private final Clock clock;

  @Override
  @Transactional
  public RecoveryCodes execute(TwoFactorPasswordCommand command) {
    User user = accounts.activeUser(command.username());
    accounts.enabledTwoFactor(command.username());
    accounts.requirePassword(user, command.password());
    return accounts.issueRecoveryCodes(command.username(), clock.instant());
  }
}
