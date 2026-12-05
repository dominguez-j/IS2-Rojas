package com.discordia.user.application.port.out;

import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;

public interface IntegrationEventPort {
  void enqueueRecoveryEmail(
      Username username, String recipient, String rawToken, Instant expiresAt);

  void enqueueSessionRevocation(Username username, Instant passwordChangedAt);

  void enqueueAccountSuspended(Username username, Instant suspendedAt);
}
