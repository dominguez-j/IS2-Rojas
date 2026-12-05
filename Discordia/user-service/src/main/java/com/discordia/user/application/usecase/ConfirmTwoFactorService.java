package com.discordia.user.application.usecase;

import com.discordia.user.application.command.ConfirmTwoFactorCommand;
import com.discordia.user.application.port.in.ConfirmTwoFactorUseCase;
import com.discordia.user.application.port.out.DevicePinRepositoryPort;
import com.discordia.user.application.port.out.SecretCipherPort;
import com.discordia.user.application.port.out.TwoFactorCodePort;
import com.discordia.user.application.result.RecoveryCodes;
import com.discordia.user.application.service.TwoFactorAccounts;
import com.discordia.user.domain.exception.InvalidTwoFactorCodeException;
import com.discordia.user.domain.exception.TwoFactorStateException;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ConfirmTwoFactorService implements ConfirmTwoFactorUseCase {
  private final TwoFactorAccounts accounts;
  private final TwoFactorRepositoryPort twoFactors;
  private final TwoFactorCodePort codes;
  private final SecretCipherPort cipher;
  private final Clock clock;
  private final DevicePinRepositoryPort devicePins;

  @Override
  @Transactional
  public RecoveryCodes execute(ConfirmTwoFactorCommand command) {
    accounts.activeUser(command.username());
    TwoFactor pending =
        twoFactors
            .findByUsernameForUpdate(command.username())
            .filter(twoFactor -> !twoFactor.enabled())
            .orElseThrow(() -> new TwoFactorStateException("two_factor_not_pending"));

    Instant now = clock.instant();
    long step =
        codes
            .matchingStep(cipher.decrypt(pending.secretCiphertext()), command.code(), now)
            .orElseThrow(InvalidTwoFactorCodeException::new);
    twoFactors.save(pending.enable(step, now));
    // Los PIN creados antes no pasaron por el segundo factor y su login no lo pide: se revocan.
    devicePins.deleteAllByUsername(command.username());
    return accounts.issueRecoveryCodes(command.username(), now);
  }
}
