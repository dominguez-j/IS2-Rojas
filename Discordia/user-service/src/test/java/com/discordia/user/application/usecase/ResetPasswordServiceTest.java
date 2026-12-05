package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.application.command.ResetPasswordCommand;
import com.discordia.user.application.port.out.DevicePinRepositoryPort;
import com.discordia.user.application.port.out.IntegrationEventPort;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.PasswordRecoveryRepositoryPort;
import com.discordia.user.application.port.out.RecoveryTokenPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.PasswordRecovery;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ResetPasswordServiceTest {

  private static final Instant NOW = Instant.parse("2026-11-24T12:00:00Z");

  @Test
  void shouldRevokeSessionsAndDevicePinsOfTheAccount() {
    UserRepositoryPort users = mock(UserRepositoryPort.class);
    PasswordRecoveryRepositoryPort recoveries = mock(PasswordRecoveryRepositoryPort.class);
    RecoveryTokenPort tokens = mock(RecoveryTokenPort.class);
    PasswordHasher passwordHasher = mock(PasswordHasher.class);
    IntegrationEventPort events = mock(IntegrationEventPort.class);
    DevicePinRepositoryPort devicePins = mock(DevicePinRepositoryPort.class);
    ResetPasswordService service =
        new ResetPasswordService(
            users,
            recoveries,
            tokens,
            passwordHasher,
            events,
            Clock.fixed(NOW, ZoneOffset.UTC),
            devicePins);
    when(tokens.hash("raw-token")).thenReturn("token-hash");
    when(recoveries.findByTokenHashForUpdate("token-hash"))
        .thenReturn(
            Optional.of(
                new PasswordRecovery(
                    UUID.randomUUID(),
                    TEST_USER,
                    "token-hash",
                    NOW.minus(Duration.ofMinutes(5)),
                    NOW.plus(Duration.ofMinutes(25)),
                    null)));
    when(users.findByUsername(TEST_USER))
        .thenReturn(
            Optional.of(
                new User(
                    "test@example.com",
                    TEST_USER,
                    "old-hash",
                    AccountStatus.ACTIVE,
                    PlatformRole.USER,
                    NOW,
                    null,
                    null,
                    null,
                    null)));
    when(passwordHasher.hash("NewPassword123")).thenReturn("new-hash");

    service.execute(new ResetPasswordCommand("raw-token", "NewPassword123"));

    verify(events).enqueueSessionRevocation(TEST_USER, NOW);
    verify(devicePins).deleteAllByUsername(TEST_USER);
  }
}
