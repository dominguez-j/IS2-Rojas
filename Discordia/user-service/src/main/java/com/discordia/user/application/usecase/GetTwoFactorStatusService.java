package com.discordia.user.application.usecase;

import com.discordia.user.application.port.in.GetTwoFactorStatusUseCase;
import com.discordia.user.application.result.TwoFactorStatus;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.RecoveryCodeRepositoryPort;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetTwoFactorStatusService implements GetTwoFactorStatusUseCase {
  private final TwoFactorRepositoryPort twoFactors;
  private final RecoveryCodeRepositoryPort recoveryCodes;

  @Override
  @Transactional(readOnly = true)
  public TwoFactorStatus execute(Username username) {
    boolean enabled = twoFactors.findByUsername(username).filter(TwoFactor::enabled).isPresent();
    int remaining = enabled ? recoveryCodes.findUnusedByUsername(username).size() : 0;
    return new TwoFactorStatus(enabled, remaining);
  }
}
