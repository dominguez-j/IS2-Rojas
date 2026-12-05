package com.discordia.user.application.usecase;

import com.discordia.user.application.command.ResetPasswordCommand;
import com.discordia.user.application.port.in.ResetPasswordUseCase;
import com.discordia.user.application.port.out.DevicePinRepositoryPort;
import com.discordia.user.application.port.out.IntegrationEventPort;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.PasswordRecoveryRepositoryPort;
import com.discordia.user.application.port.out.RecoveryTokenPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.InvalidRecoveryTokenException;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.PasswordRecovery;
import com.discordia.user.domain.model.User;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ResetPasswordService implements ResetPasswordUseCase {
  private final UserRepositoryPort users;
  private final PasswordRecoveryRepositoryPort recoveries;
  private final RecoveryTokenPort tokens;
  private final PasswordHasher passwordHasher;
  private final IntegrationEventPort events;
  private final Clock clock;
  private final DevicePinRepositoryPort devicePins;

  @Override
  @Transactional
  public void execute(ResetPasswordCommand command) {
    Instant now = clock.instant();
    PasswordRecovery recovery =
        recoveries
            .findByTokenHashForUpdate(tokens.hash(command.token()))
            .filter(candidate -> candidate.isUsableAt(now))
            .orElseThrow(InvalidRecoveryTokenException::new);
    User current =
        users
            .findByUsername(recovery.username())
            .orElseThrow(() -> new UserNotFoundException("User not found"));
    User updated =
        new User(
            current.email(),
            current.username(),
            passwordHasher.hash(command.newPassword()),
            current.accountStatus(),
            current.platformRole(),
            current.createdAt(),
            now,
            current.username(),
            current.deletedAt(),
            current.deletedBy());
    users.save(updated);
    recoveries.invalidateActiveForUser(current.username(), now);
    // Quien recupera la contraseña puede estar echando a alguien que entró a su cuenta: además de
    // las sesiones se revocan los PIN, que darían acceso sin la contraseña nueva.
    devicePins.deleteAllByUsername(current.username());
    events.enqueueSessionRevocation(current.username(), now);
  }
}
