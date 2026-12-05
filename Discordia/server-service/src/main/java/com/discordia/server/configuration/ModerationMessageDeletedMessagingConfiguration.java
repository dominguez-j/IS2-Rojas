package com.discordia.server.configuration;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cola de los eventos de auditoría de borrado de mensajes y su DLQ. El exchange es de Messaging;
 * declararlo con los mismos parámetros es idempotente y permite arrancar este servicio aunque
 * Messaging no lo haya creado. Un mensaje que no se puede procesar va a la DLQ en vez de
 * reintentarse para siempre.
 */
@Configuration
@ConditionalOnProperty(name = "moderation.messaging-audit.listener-enabled", havingValue = "true")
public class ModerationMessageDeletedMessagingConfiguration {

  @Bean
  TopicExchange moderationEventsExchange(ModerationMessageDeletedProperties properties) {
    return new TopicExchange(properties.exchange(), true, false);
  }

  @Bean
  Queue moderationMessageDeletedQueue(ModerationMessageDeletedProperties properties) {
    return QueueBuilder.durable(properties.queue())
        .deadLetterExchange("")
        .deadLetterRoutingKey(properties.deadLetterQueue())
        .build();
  }

  @Bean
  Queue moderationMessageDeletedDeadLetterQueue(ModerationMessageDeletedProperties properties) {
    return QueueBuilder.durable(properties.deadLetterQueue()).build();
  }

  @Bean
  Binding moderationMessageDeletedBinding(
      Queue moderationMessageDeletedQueue,
      TopicExchange moderationEventsExchange,
      ModerationMessageDeletedProperties properties) {
    return BindingBuilder.bind(moderationMessageDeletedQueue)
        .to(moderationEventsExchange)
        .with(properties.routingKey());
  }
}
