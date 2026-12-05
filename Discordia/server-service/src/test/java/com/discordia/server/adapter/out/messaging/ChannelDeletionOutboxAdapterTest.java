package com.discordia.server.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.discordia.server.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.server.application.port.out.PushPermissionChanges;
import com.discordia.server.configuration.ServerEventsProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import tools.jackson.databind.ObjectMapper;

class ChannelDeletionOutboxAdapterTest {

  private static final Instant NOW = Instant.parse("2026-10-13T12:00:00Z");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

  @Test
  void enqueuesTheChannelDeletedEventWithItsContract() {
    OutboxEventRepository repository = mock(OutboxEventRepository.class);
    ChannelDeletionOutboxAdapter adapter =
        new ChannelDeletionOutboxAdapter(
            repository,
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC),
            new StaticListableBeanFactory().getBeanProvider(PushPermissionChanges.class),
            new ServerEventsProperties("server.events", "channel.deleted.v1"));

    adapter.channelDeleted(CHANNEL_ID, SERVER_ID, "mateo");

    ArgumentCaptor<OutboxEventEntity> event = ArgumentCaptor.forClass(OutboxEventEntity.class);
    verify(repository).save(event.capture());
    OutboxEventEntity saved = event.getValue();
    assertThat(saved.getEventType()).isEqualTo("ChannelDeleted.v1");
    assertThat(saved.getRoutingKey()).isEqualTo("channel.deleted.v1");
    assertThat(saved.getExchangeName()).isEqualTo("server.events");
    assertThat(saved.getCreatedAt()).isEqualTo(NOW);
    assertThat(saved.getPayload())
        .contains("\"type\":\"channel.deleted\"")
        .contains("\"channelId\":\"" + CHANNEL_ID + "\"")
        .contains("\"serverId\":\"" + SERVER_ID + "\"")
        .contains("\"deletedBy\":\"mateo\"")
        .contains("\"occurredAt\":\"2026-10-13T12:00:00Z\"");
  }

  @Test
  void defaultsTheExchangeAndRoutingKeyWhenPropertiesAreMissing() {
    ServerEventsProperties properties = new ServerEventsProperties(" ", null);

    assertThat(properties.exchange()).isEqualTo("server.events");
    assertThat(properties.routingKey()).isEqualTo("channel.deleted.v1");
  }
}
