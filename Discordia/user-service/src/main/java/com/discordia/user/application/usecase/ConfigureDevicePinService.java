package com.discordia.user.application.usecase;

import com.discordia.user.application.command.ConfigureDevicePinCommand;
import com.discordia.user.application.command.VerifyTwoFactorCommand;
import com.discordia.user.application.port.in.ConfigureDevicePinUseCase;
import com.discordia.user.application.port.in.VerifyTwoFactorUseCase;
import com.discordia.user.application.port.out.DevicePinRepositoryPort;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.RecoveryTokenPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.DevicePinRegistration;
import com.discordia.user.domain.exception.PasswordMismatchException;
import com.discordia.user.domain.exception.PinRequiresPasswordException;
import com.discordia.user.domain.exception.TwoFactorCodeRequiredException;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.DevicePin;
import com.discordia.user.domain.model.TwoFactor;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Pin;
import com.discordia.user.domain.port.out.TwoFactorRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * El login con PIN no vence y no pide segundo factor: si alcanzara con el access token para crear
 * un PIN, quien robe un token de 15 minutos se quedaría con un acceso permanente que además se
 * saltea el 2FA. Por eso se reautentica con la contraseña y, si la cuenta lo tiene, con el código.
 */
@Service
@RequiredArgsConstructor
public class ConfigureDevicePinService implements ConfigureDevicePinUseCase {
  private final UserRepositoryPort users;
  private final DevicePinRepositoryPort devicePins;
  private final PasswordHasher passwordHasher;
  // Genera y hashea secretos aleatorios; se usa igual que para los tokens de recupero.
  private final RecoveryTokenPort secrets;
  private final TwoFactorRepositoryPort twoFactors;
  private final VerifyTwoFactorUseCase verifyTwoFactor;
  private final Clock clock;

  @Override
  @Transactional
  public DevicePinRegistration execute(ConfigureDevicePinCommand command) {
    Pin pin = new Pin(command.pin());
    User user =
        users
            .findByUsername(command.username())
            .filter(
                candidate ->
                    candidate.deletedAt() == null
                        && candidate.accountStatus() == AccountStatus.ACTIVE)
            .orElseThrow(() -> new UserNotFoundException("User not found"));
    reauthenticate(user, command);

    Instant now = clock.instant();
    String deviceSecret = secrets.generate();
    String pinHash = passwordHasher.hash(pin.value());
    String deviceSecretHash = secrets.hash(deviceSecret);
    DevicePin devicePin =
        devicePins
            .findByUsernameAndDeviceId(command.username(), command.deviceId())
            .map(existing -> existing.reconfigure(pinHash, deviceSecretHash, now))
            .orElseGet(
                () ->
                    DevicePin.configure(
                        command.username(), command.deviceId(), pinHash, deviceSecretHash, now));
    devicePins.save(devicePin);
    return new DevicePinRegistration(command.deviceId(), deviceSecret);
  }

  // La contraseña va antes que el código para no gastar un código TOTP o de recuperación en un
  // pedido que igual se iba a rechazar.
  private void reauthenticate(User user, ConfigureDevicePinCommand command) {
    if (user.password() == null) {
      throw new PinRequiresPasswordException();
    }
    if (command.password() == null
        || !passwordHasher.matches(command.password(), user.password())) {
      throw new PasswordMismatchException();
    }
    boolean twoFactorEnabled =
        twoFactors.findByUsername(user.username()).filter(TwoFactor::enabled).isPresent();
    if (!twoFactorEnabled) {
      return;
    }
    if (command.twoFactorCode() == null || command.twoFactorCode().isBlank()) {
      throw new TwoFactorCodeRequiredException();
    }
    verifyTwoFactor.execute(new VerifyTwoFactorCommand(user.username(), command.twoFactorCode()));
  }
}
