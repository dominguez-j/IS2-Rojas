package com.discordia.gateway.auth.device;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.gateway.auth.SessionRevocationPublisher;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

class DeviceAccountRemovalServiceTest {

  private final DeviceAccountsRepository accounts = mock(DeviceAccountsRepository.class);

  @Test
  void refusesNegativeOrFractionalRetention() {
    for (var invalidRetention : new Duration[] {Duration.ofSeconds(-1), Duration.ofMillis(1)}) {
      assertThatThrownBy(() -> service(invalidRetention))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("DEVICE_ACCOUNTS_EXPIRED_RETENTION");
    }
  }

  @Test
  void keepsTheCredentialErrorIfTheInstallationExpiresWhileStartingRemoval() {
    var installation = UUID.randomUUID();
    var expiration = DeviceAccountException.Reason.DEVICE_SESSION_REQUIRED.failure();
    when(accounts.beginRemoval(installation, "account")).thenReturn(Mono.error(expiration));

    assertThatThrownBy(() -> service(Duration.ZERO).remove(installation, "account").block())
        .isSameAs(expiration);
  }

  private DeviceAccountRemovalService service(Duration retention) {
    return new DeviceAccountRemovalService(
        accounts,
        mock(LinkedDeviceSessions.class),
        mock(SessionRevocationPublisher.class),
        Duration.ofSeconds(2),
        retention);
  }
}
