package com.discordia.user.adapter.out.messaging;

import com.discordia.user.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.user.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.user.application.port.out.IntegrationEventPort;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class OutboxIntegrationEventAdapter implements IntegrationEventPort {
  private final OutboxEventRepository repository;
  private final ObjectMapper objectMapper;
  private final String frontendUrl;
  private final String recoveryRoutingKey;
  private final String sessionRoutingKey;

  public OutboxIntegrationEventAdapter(
      OutboxEventRepository repository,
      ObjectMapper objectMapper,
      @Value("${password-recovery.frontend-url}") String frontendUrl,
      @Value("${outbox.recovery-routing-key}") String recoveryRoutingKey,
      @Value("${outbox.session-routing-key}") String sessionRoutingKey) {
    this.repository = repository;
    this.objectMapper = objectMapper;
    this.frontendUrl = frontendUrl;
    this.recoveryRoutingKey = recoveryRoutingKey;
    this.sessionRoutingKey = sessionRoutingKey;
  }

  @Override
  public void enqueueRecoveryEmail(
      Username username, String recipient, String rawToken, Instant expiresAt) {
    UUID eventId = UUID.randomUUID();
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("message_id", eventId.toString());
    payload.put("correlation_id", username.value());
    payload.put("recipient", recipient);
    payload.put("template_id", "password-recovery");
    payload.put("template_version", 1);
    payload.put("recovery_url", frontendUrl + "?token=" + rawToken);
    payload.put("expires_at", expiresAt.toString());
    save(eventId, "PasswordRecoveryEmailRequested.v1", recoveryRoutingKey, payload);
  }

  @Override
  public void enqueueSessionRevocation(Username username, Instant passwordChangedAt) {
    UUID eventId = UUID.randomUUID();
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("event_id", eventId.toString());
    payload.put("username", username.value());
    payload.put("occurred_at", passwordChangedAt.toString());
    save(eventId, "UserPasswordChanged.v2", sessionRoutingKey, payload);
  }

  @Override
  public void enqueueAccountSuspended(Username username, Instant suspendedAt) {
    UUID eventId = UUID.randomUUID();
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("event_id", eventId.toString());
    payload.put("username", username.value());
    payload.put("occurred_at", suspendedAt.toString());
    save(eventId, "UserSuspended.v1", sessionRoutingKey, payload);
  }

  private void save(
      UUID eventId, String eventType, String routingKey, Map<String, Object> payload) {
    repository.save(
        new OutboxEventEntity(
            eventId,
            eventType,
            routingKey,
            objectMapper.writeValueAsString(payload),
            Instant.now(),
            null,
            0,
            null));
  }
}
