package com.discordia.user.application.usecase;

import com.discordia.user.application.command.TwoFactorPasswordCommand;
import com.discordia.user.application.port.in.DisableTwoFactorUseCase;
import com.discordia.user.application.port.out.DevicePinRepositoryPort;
import com.discordia.user.application.service.TwoFactorAccounts;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.port.out.RecoveryCodeRepositoryPort;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DisableTwoFactorService implements DisableTwoFactorUseCase {
  private final TwoFactorAccounts accounts;
  private final TwoFactorRepositoryPort twoFactors;
  private final RecoveryCodeRepositoryPort recoveryCodes;
  private final DevicePinRepositoryPort devicePins;

  @Override
  @Transactional
  public void execute(TwoFactorPasswordCommand command) {
    User user = accounts.activeUser(command.username());
    accounts.enabledTwoFactor(command.username());
    accounts.requirePassword(user, command.password());
    recoveryCodes.deleteByUsername(command.username());
    twoFactors.deleteByUsername(command.username());
    // Cambia cómo se protege la cuenta: los PIN existentes se vuelven a configurar con la
    // contraseña, por si alguno lo creó otra persona.
    devicePins.deleteAllByUsername(command.username());
  }
}
