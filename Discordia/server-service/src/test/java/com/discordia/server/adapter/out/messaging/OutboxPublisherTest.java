package com.discordia.server.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.server.configuration.ServerEventsProperties;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class OutboxPublisherTest {

  @Test
  void publishesPendingEventsAndMarksThemAcknowledged() {
    OutboxEventRepository repository = mock(OutboxEventRepository.class);
    RabbitTemplate template = mock(RabbitTemplate.class);
    OutboxEventEntity event =
        new OutboxEventEntity(
            UUID.randomUUID(),
            "ChannelDeleted.v1",
            "channel.deleted.v1",
            "{\"type\":\"channel.deleted\"}",
            Instant.now(),
            null,
            0,
            null);
    event.setExchangeName("server.events");
    when(repository.findByPublishedAtIsNullOrderByCreatedAtAsc(any())).thenReturn(List.of(event));
    doAnswer(
            invocation -> {
              CorrelationData correlation = invocation.getArgument(4);
              correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
              return null;
            })
        .when(template)
        .convertAndSend(
            anyString(),
            anyString(),
            any(Object.class),
            any(MessagePostProcessor.class),
            any(CorrelationData.class));

    new OutboxPublisher(repository, template, new ServerEventsProperties(null, null))
        .publishPending();

    assertThat(event.getPublishedAt()).isNotNull();
    assertThat(event.getLastError()).isNull();
    verify(template)
        .convertAndSend(
            eq("server.events"),
            eq("channel.deleted.v1"),
            eq("{\"type\":\"channel.deleted\"}"),
            any(MessagePostProcessor.class),
            any(CorrelationData.class));
    verify(repository).save(event);
  }

  @Test
  void keepsTheEventPendingWhenTheBrokerRejectsIt() {
    OutboxEventRepository repository = mock(OutboxEventRepository.class);
    RabbitTemplate template = mock(RabbitTemplate.class);
    OutboxEventEntity event =
        new OutboxEventEntity(
            UUID.randomUUID(),
            "ChannelDeleted.v1",
            "channel.deleted.v1",
            "{}",
            Instant.now(),
            null,
            0,
            null);
    when(repository.findByPublishedAtIsNullOrderByCreatedAtAsc(any())).thenReturn(List.of(event));
    doAnswer(
            invocation -> {
              CorrelationData correlation = invocation.getArgument(4);
              correlation.getFuture().complete(new CorrelationData.Confirm(false, "rechazado"));
              return null;
            })
        .when(template)
        .convertAndSend(
            anyString(),
            anyString(),
            any(Object.class),
            any(MessagePostProcessor.class),
            any(CorrelationData.class));

    new OutboxPublisher(repository, template, new ServerEventsProperties(null, null))
        .publishPending();

    assertThat(event.getPublishedAt()).isNull();
    assertThat(event.getAttempts()).isEqualTo(1);
    assertThat(event.getLastError()).isEqualTo("rechazado");
  }
}
