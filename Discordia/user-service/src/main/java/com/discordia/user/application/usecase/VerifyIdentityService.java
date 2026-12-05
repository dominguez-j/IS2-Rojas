package com.discordia.user.application.usecase;

import com.discordia.user.application.command.VerifyIdentityCommand;
import com.discordia.user.application.port.in.VerifyIdentityUseCase;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.VerifiedIdentity;
import com.discordia.user.domain.exception.InvalidCredentialsException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VerifyIdentityService implements VerifyIdentityUseCase {
  private final UserRepositoryPort userRepositoryPort;
  private final PasswordHasher passwordHasher;
  private final TwoFactorRepositoryPort twoFactors;

  @Override
  public VerifiedIdentity execute(VerifyIdentityCommand command) {
    String identifier = command.identifier().trim().toLowerCase(Locale.ROOT);
    Optional<User> user =
        userRepositoryPort.findByEmail(identifier).or(() -> findByUsername(identifier));

    if (user.isEmpty()
        || user.get().deletedAt() != null
        || user.get().accountStatus() != AccountStatus.ACTIVE
        || user.get().password() == null
        || !passwordHasher.matches(command.password(), user.get().password())) {
      throw new InvalidCredentialsException("Invalid credentials");
    }

    boolean twoFactorRequired =
        twoFactors.findByUsername(user.get().username()).filter(TwoFactor::enabled).isPresent();
    return new VerifiedIdentity(
        user.get().username(), user.get().platformRole(), twoFactorRequired);
  }

  private Optional<User> findByUsername(String identifier) {
    try {
      return userRepositoryPort.findByUsername(new Username(identifier));
    } catch (RuntimeException ignored) {
      return Optional.empty();
    }
  }
}
