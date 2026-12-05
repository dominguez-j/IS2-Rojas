package com.discordia.user.application.usecase;

import com.discordia.user.application.command.VerifyTwoFactorCommand;
import com.discordia.user.application.port.in.VerifyTwoFactorUseCase;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.SecretCipherPort;
import com.discordia.user.application.port.out.TwoFactorCodePort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.TwoFactorVerification;
import com.discordia.user.application.result.VerifiedIdentity;
import com.discordia.user.application.service.TwoFactorAccounts;
import com.discordia.user.domain.exception.InvalidTwoFactorCodeException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.RecoveryCode;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.RecoveryCodeRepositoryPort;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Segundo paso del login. El gateway ya verificó la contraseña y guarda el desafío con su contador
 * de intentos; acá solo se decide si el código es válido. Cualquier rechazo (cuenta inactiva, 2FA
 * desactivado entre pasos, código incorrecto o reutilizado) responde igual para no dar pistas.
 */
@Service
@RequiredArgsConstructor
public class VerifyTwoFactorService implements VerifyTwoFactorUseCase {
  private static final Pattern TOTP_CODE = Pattern.compile("^\\d{6}$");

  private final UserRepositoryPort users;
  private final TwoFactorRepositoryPort twoFactors;
  private final RecoveryCodeRepositoryPort recoveryCodes;
  private final PasswordHasher passwordHasher;
  private final TwoFactorCodePort codes;
  private final SecretCipherPort cipher;
  private final Clock clock;

  @Override
  @Transactional
  public TwoFactorVerification execute(VerifyTwoFactorCommand command) {
    Username username = command.username();
    User user =
        users
            .findByUsername(username)
            .filter(
                candidate ->
                    candidate.deletedAt() == null
                        && candidate.accountStatus() == AccountStatus.ACTIVE)
            .orElseThrow(InvalidTwoFactorCodeException::new);
    TwoFactor twoFactor =
        twoFactors
            .findByUsernameForUpdate(username)
            .filter(TwoFactor::enabled)
            .orElseThrow(InvalidTwoFactorCodeException::new);
    VerifiedIdentity identity = new VerifiedIdentity(user.username(), user.platformRole());
    Instant now = clock.instant();

    String code = command.code().strip();
    if (TOTP_CODE.matcher(code).matches()) {
      long step =
          codes.matchingStep(cipher.decrypt(twoFactor.secretCiphertext()), code, now).stream()
              .filter(twoFactor::acceptsStep)
              .findFirst()
              .orElseThrow(InvalidTwoFactorCodeException::new);
      twoFactors.save(twoFactor.registerUsedStep(step, now));
      return new TwoFactorVerification(
          identity, false, recoveryCodes.findUnusedByUsername(username).size());
    }

    String recoveryCode =
        TwoFactorAccounts.normalizeRecoveryCode(code)
            .orElseThrow(InvalidTwoFactorCodeException::new);
    List<RecoveryCode> unused = recoveryCodes.findUnusedByUsername(username);
    RecoveryCode match =
        unused.stream()
            .filter(candidate -> passwordHasher.matches(recoveryCode, candidate.codeHash()))
            .findFirst()
            .orElseThrow(InvalidTwoFactorCodeException::new);
    recoveryCodes.save(match.use(now));
    return new TwoFactorVerification(identity, true, unused.size() - 1);
  }
}
