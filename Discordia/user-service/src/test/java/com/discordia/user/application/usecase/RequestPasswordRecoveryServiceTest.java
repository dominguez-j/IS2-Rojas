package com.discordia.user.application.usecase;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import com.discordia.user.application.port.out.IntegrationEventPort;
import com.discordia.user.application.port.out.PasswordRecoveryRepositoryPort;
import com.discordia.user.application.port.out.RecoveryTokenPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class RequestPasswordRecoveryServiceTest {

  @Test
  void acceptsMaximumOneHourTtl() {
    assertDoesNotThrow(() -> service(Duration.ofHours(1)));
  }

  @Test
  void rejectsTtlLongerThanOneHour() {
    assertThrows(IllegalArgumentException.class, () -> service(Duration.ofHours(1).plusNanos(1)));
  }

  @Test
  void rejectsNonPositiveTtl() {
    assertThrows(IllegalArgumentException.class, () -> service(Duration.ZERO));
    assertThrows(IllegalArgumentException.class, () -> service(Duration.ofSeconds(-1)));
  }

  private RequestPasswordRecoveryService service(Duration ttl) {
    return new RequestPasswordRecoveryService(
        mock(UserRepositoryPort.class),
        mock(PasswordRecoveryRepositoryPort.class),
        mock(RecoveryTokenPort.class),
        mock(IntegrationEventPort.class),
        Clock.systemUTC(),
        ttl,
        Duration.ofMinutes(15),
        3);
  }
}
