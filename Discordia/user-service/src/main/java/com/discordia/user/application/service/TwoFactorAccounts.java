package com.discordia.user.application.service;

import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.TwoFactorCodePort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.RecoveryCodes;
import com.discordia.user.domain.exception.PasswordMismatchException;
import com.discordia.user.domain.exception.TwoFactorStateException;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.RecoveryCode;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.RecoveryCodeRepositoryPort;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Reglas compartidas por los casos de uso del segundo factor. */
@Component
@RequiredArgsConstructor
public class TwoFactorAccounts {
  public static final int RECOVERY_CODE_COUNT = 10;
  private static final Pattern RECOVERY_CODE = Pattern.compile("^[a-z0-9]{8}$");

  private final UserRepositoryPort users;
  private final TwoFactorRepositoryPort twoFactors;
  private final RecoveryCodeRepositoryPort recoveryCodes;
  private final PasswordHasher passwordHasher;
  private final TwoFactorCodePort codes;

  public User activeUser(Username username) {
    return users
        .findByUsername(username)
        .filter(user -> user.deletedAt() == null && user.accountStatus() == AccountStatus.ACTIVE)
        .orElseThrow(() -> new UserNotFoundException("User not found"));
  }

  public TwoFactor enabledTwoFactor(Username username) {
    return twoFactors
        .findByUsername(username)
        .filter(TwoFactor::enabled)
        .orElseThrow(() -> new TwoFactorStateException("two_factor_not_enabled"));
  }

  public void requirePassword(User user, String password) {
    if (user.password() == null || !passwordHasher.matches(password, user.password())) {
      throw new PasswordMismatchException();
    }
  }

  /** Genera una lista nueva que reemplaza a la anterior y la devuelve en claro por única vez. */
  public RecoveryCodes issueRecoveryCodes(Username username, Instant now) {
    List<String> plain = new ArrayList<>(RECOVERY_CODE_COUNT);
    List<RecoveryCode> stored = new ArrayList<>(RECOVERY_CODE_COUNT);
    for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
      String code = codes.newRecoveryCode();
      plain.add(code);
      stored.add(RecoveryCode.issue(username, passwordHasher.hash(code), now));
    }
    recoveryCodes.replaceAll(username, stored);
    return new RecoveryCodes(plain);
  }

  /**
   * Acepta el código como lo tipee el usuario (mayúsculas, espacios o sin guion) y lo lleva al
   * formato {@code xxxx-xxxx} con el que se hasheó.
   */
  public static Optional<String> normalizeRecoveryCode(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    String compact = raw.replaceAll("[\\s-]", "").toLowerCase(Locale.ROOT);
    if (!RECOVERY_CODE.matcher(compact).matches()) {
      return Optional.empty();
    }
    return Optional.of(compact.substring(0, 4) + "-" + compact.substring(4));
  }
}
