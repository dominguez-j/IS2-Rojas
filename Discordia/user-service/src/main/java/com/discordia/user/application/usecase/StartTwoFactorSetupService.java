package com.discordia.user.application.usecase;

import com.discordia.user.application.port.in.StartTwoFactorSetupUseCase;
import com.discordia.user.application.port.out.SecretCipherPort;
import com.discordia.user.application.port.out.TwoFactorCodePort;
import com.discordia.user.application.result.TwoFactorSetup;
import com.discordia.user.application.service.TwoFactorAccounts;
import com.discordia.user.domain.exception.TwoFactorStateException;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StartTwoFactorSetupService implements StartTwoFactorSetupUseCase {
  private final TwoFactorAccounts accounts;
  private final TwoFactorRepositoryPort twoFactors;
  private final TwoFactorCodePort codes;
  private final SecretCipherPort cipher;
  private final Clock clock;

  /**
   * Solo aplica a cuentas con contraseña: el segundo factor se pide en el login con email y
   * contraseña, así que una cuenta que solo entra con Google no ganaría nada. Repetir la llamada
   * antes de confirmar reemplaza el secreto pendiente.
   */
  @Override
  @Transactional
  public TwoFactorSetup execute(Username username) {
    User user = accounts.activeUser(username);
    if (user.password() == null) {
      throw new TwoFactorStateException("two_factor_requires_password");
    }
    Optional<TwoFactor> existing = twoFactors.findByUsername(username);
    if (existing.filter(TwoFactor::enabled).isPresent()) {
      throw new TwoFactorStateException("two_factor_already_enabled");
    }

    Instant now = clock.instant();
    String secret = codes.newSecret();
    String ciphertext = cipher.encrypt(secret);
    twoFactors.save(
        existing
            .map(pending -> pending.restart(ciphertext, now))
            .orElseGet(() -> TwoFactor.pending(username, ciphertext, now)));
    return new TwoFactorSetup(secret, codes.provisioningUri(username.value(), secret));
  }
}
