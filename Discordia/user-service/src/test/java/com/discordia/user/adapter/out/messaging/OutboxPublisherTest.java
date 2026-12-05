package com.discordia.user.adapter.out.messaging;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.adapter.out.persistence.outbox.*;
import com.discordia.user.configuration.secrets.RabbitSecretVault;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class OutboxPublisherTest {
  @Test
  void publishesToPerEventExchangeAndRetainsDefaultForExistingEvents() {
    var repository = mock(OutboxEventRepository.class);
    var template = mock(RabbitTemplate.class);
    var legacy =
        new OutboxEventEntity(
            UUID.randomUUID(), "legacy", "old.route", "{}", Instant.now(), null, 0, null);
    var avatar =
        new OutboxEventEntity(
            UUID.randomUUID(), "avatar", "avatar.delete.v1", "{}", Instant.now(), null, 0, null);
    avatar.setExchangeName("avatar.commands");
    when(repository.findByPublishedAtIsNullOrderByCreatedAtAsc(any()))
        .thenReturn(List.of(legacy, avatar));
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
            any(org.springframework.amqp.core.MessagePostProcessor.class),
            any(CorrelationData.class));
    var secrets = mock(RabbitSecretVault.class);
    when(secrets.outboxExchange()).thenReturn("notifications.commands");
    var publisher = new OutboxPublisher(repository, template, secrets);
    publisher.publishPending();
    assertThat(legacy.getPublishedAt()).isNotNull();
    assertThat(avatar.getPublishedAt()).isNotNull();
    verify(template)
        .convertAndSend(
            eq("notifications.commands"),
            eq("old.route"),
            eq("{}"),
            any(org.springframework.amqp.core.MessagePostProcessor.class),
            any(CorrelationData.class));
    verify(template)
        .convertAndSend(
            eq("avatar.commands"),
            eq("avatar.delete.v1"),
            eq("{}"),
            any(org.springframework.amqp.core.MessagePostProcessor.class),
            any(CorrelationData.class));
  }
}
