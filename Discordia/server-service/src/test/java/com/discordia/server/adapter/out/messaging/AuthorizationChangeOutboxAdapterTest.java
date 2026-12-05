package com.discordia.server.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.discordia.server.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.out.PushPermissionChanges;
import com.discordia.server.configuration.AuthorizationEventsProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import tools.jackson.databind.ObjectMapper;

class AuthorizationChangeOutboxAdapterTest {

  private static final Instant NOW = Instant.parse("2026-11-11T12:00:00Z");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Test
  void enqueuesTheAuthorizationChangedEventWithItsContract() {
    OutboxEventRepository repository = mock(OutboxEventRepository.class);
    AuthorizationChangeOutboxAdapter adapter =
        new AuthorizationChangeOutboxAdapter(
            repository,
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC),
            new StaticListableBeanFactory().getBeanProvider(PushPermissionChanges.class),
            new AuthorizationEventsProperties("server.events", "server.authorization.changed.v1"));

    adapter.authorizationChanged(
        SERVER_ID, List.of(CHANNEL_ID), List.of("lucia"), AuthorizationChangeReason.ROLE_ASSIGNED);

    ArgumentCaptor<OutboxEventEntity> event = ArgumentCaptor.forClass(OutboxEventEntity.class);
    verify(repository).save(event.capture());
    OutboxEventEntity saved = event.getValue();
    assertThat(saved.getEventType()).isEqualTo("ServerAuthorizationChanged.v1");
    assertThat(saved.getRoutingKey()).isEqualTo("server.authorization.changed.v1");
    assertThat(saved.getExchangeName()).isEqualTo("server.events");
    assertThat(saved.getCreatedAt()).isEqualTo(NOW);
    assertThat(saved.getPayload())
        .contains("\"type\":\"server.authorization.changed\"")
        .contains("\"version\":1")
        .contains("\"serverId\":\"" + SERVER_ID + "\"")
        .contains("\"channelIds\":[\"" + CHANNEL_ID + "\"]")
        .contains("\"usernames\":[\"lucia\"]")
        .contains("\"reason\":\"role_assigned\"")
        .contains("\"occurredAt\":\"2026-11-11T12:00:00Z\"");
  }

  @Test
  void defaultsTheExchangeAndRoutingKeyWhenPropertiesAreMissing() {
    AuthorizationEventsProperties properties = new AuthorizationEventsProperties(" ", null);

    assertThat(properties.exchange()).isEqualTo("server.events");
    assertThat(properties.routingKey()).isEqualTo("server.authorization.changed.v1");
  }
}
