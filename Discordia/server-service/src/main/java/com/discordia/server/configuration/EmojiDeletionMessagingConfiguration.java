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
 * Exchange de comandos donde se piden las bajas y cola propia de confirmaciones con su DLQ. Los dos
 * exchanges son de BIS; declararlos con los mismos parámetros es idempotente y deja arrancar este
 * servicio aunque BIS todavía no los haya creado. Un pedido que no encuentra la cola de BIS vuelve
 * como no ruteado y el outbox lo reintenta.
 */
@Configuration
@ConditionalOnProperty(name = "emojis.deletion.listener-enabled", havingValue = "true")
public class EmojiDeletionMessagingConfiguration {

  @Bean
  TopicExchange emojiCommandsExchange(EmojiDeletionProperties properties) {
    return new TopicExchange(properties.commandsExchange(), true, false);
  }

  @Bean
  TopicExchange emojiDeletionEventsExchange(EmojiDeletionProperties properties) {
    return new TopicExchange(properties.eventsExchange(), true, false);
  }

  @Bean
  Queue emojiDeletedQueue(EmojiDeletionProperties properties) {
    return QueueBuilder.durable(properties.queue())
        .deadLetterExchange("")
        .deadLetterRoutingKey(properties.deadLetterQueue())
        .build();
  }

  @Bean
  Queue emojiDeletedDeadLetterQueue(EmojiDeletionProperties properties) {
    return QueueBuilder.durable(properties.deadLetterQueue()).build();
  }

  @Bean
  Binding emojiDeletedBinding(
      Queue emojiDeletedQueue,
      TopicExchange emojiDeletionEventsExchange,
      EmojiDeletionProperties properties) {
    return BindingBuilder.bind(emojiDeletedQueue)
        .to(emojiDeletionEventsExchange)
        .with(properties.completedRoutingKey());
  }
}
