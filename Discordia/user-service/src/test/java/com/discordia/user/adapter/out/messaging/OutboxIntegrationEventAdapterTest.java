package com.discordia.user.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.discordia.user.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.user.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class OutboxIntegrationEventAdapterTest {

  @Test
  void usesUsernameAsRecoveryEmailCorrelationId() {
    OutboxEventRepository repository = mock(OutboxEventRepository.class);
    OutboxIntegrationEventAdapter adapter =
        new OutboxIntegrationEventAdapter(
            repository,
            new ObjectMapper(),
            "https://frontend.example/recover-password",
            "email.send.v1",
            "auth.sessions.revoke.v2");

    adapter.enqueueRecoveryEmail(
        new Username("testuser"),
        "user@example.com",
        "raw-token",
        Instant.parse("2026-10-02T03:00:00Z"));

    ArgumentCaptor<OutboxEventEntity> event = ArgumentCaptor.forClass(OutboxEventEntity.class);
    verify(repository).save(event.capture());
    assertThat(event.getValue().getPayload()).contains("\"correlation_id\":\"testuser\"");
  }

  @Test
  void routesSuspensionToTheGatewaySessionRevocationContract() {
    OutboxEventRepository repository = mock(OutboxEventRepository.class);
    OutboxIntegrationEventAdapter adapter =
        new OutboxIntegrationEventAdapter(
            repository,
            new ObjectMapper(),
            "https://frontend.example/recover-password",
            "email.send.v1",
            "auth.sessions.revoke.v2");

    adapter.enqueueAccountSuspended(
        new Username("testuser"), Instant.parse("2026-10-02T03:00:00Z"));

    ArgumentCaptor<OutboxEventEntity> event = ArgumentCaptor.forClass(OutboxEventEntity.class);
    verify(repository).save(event.capture());
    assertThat(event.getValue().getEventType()).isEqualTo("UserSuspended.v1");
    assertThat(event.getValue().getRoutingKey()).isEqualTo("auth.sessions.revoke.v2");
    assertThat(event.getValue().getPayload()).contains("\"username\":\"testuser\"");
  }
}
