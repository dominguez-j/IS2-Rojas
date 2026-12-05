package com.discordia.gateway.auth.device;

import java.time.Duration;
import java.util.UUID;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(name = "ACCOUNT_SWITCHER_ENABLED", havingValue = "true")
class DeviceRevocationConfirmationListener {
  private final DeviceAccountsRepository accounts;
  private final ObjectMapper json;
  private final Duration timeout;

  DeviceRevocationConfirmationListener(
      DeviceAccountsRepository accounts,
      ObjectMapper json,
      @Value("${DEVICE_ACCOUNTS_IO_TIMEOUT:PT2S}") Duration timeout) {
    this.accounts = accounts;
    this.json = json;
    this.timeout = timeout;
  }

  @RabbitListener(
      id = "deviceRevocationConfirmation",
      queues =
          "${SESSION_REVOKED_NS_CONFIRMATION_QUEUE:gateway.auth.session.revocation-applied.ns.v1}")
  public void confirm(byte[] payload) {
    Applied applied;
    try {
      applied = json.readValue(payload, Applied.class);
    } catch (JacksonException error) {
      throw new AmqpRejectAndDontRequeueException("Invalid NS revocation confirmation", error);
    }
    if (applied == null || applied.event_id() == null || applied.session_id() == null) {
      throw new AmqpRejectAndDontRequeueException("Missing NS revocation confirmation IDs");
    }
    accounts.acknowledgeRevocation(applied.event_id(), applied.session_id()).block(timeout);
  }

  private record Applied(UUID event_id, UUID session_id) {}
}
