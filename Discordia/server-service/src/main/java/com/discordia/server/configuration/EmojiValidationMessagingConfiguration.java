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
 * Cola de resultados de validación de emojis y su DLQ. El exchange es de BIS; declararlo con los
 * mismos parámetros es idempotente y permite arrancar este servicio aunque BIS no lo haya creado.
 * Un mensaje que no se puede procesar va a la DLQ en vez de reintentarse para siempre.
 */
@Configuration
@ConditionalOnProperty(name = "emojis.validation.listener-enabled", havingValue = "true")
public class EmojiValidationMessagingConfiguration {

  @Bean
  TopicExchange emojiEventsExchange(EmojiValidationProperties properties) {
    return new TopicExchange(properties.exchange(), true, false);
  }

  @Bean
  Queue emojiValidatedQueue(EmojiValidationProperties properties) {
    return QueueBuilder.durable(properties.queue())
        .deadLetterExchange("")
        .deadLetterRoutingKey(properties.deadLetterQueue())
        .build();
  }

  @Bean
  Queue emojiValidatedDeadLetterQueue(EmojiValidationProperties properties) {
    return QueueBuilder.durable(properties.deadLetterQueue()).build();
  }

  @Bean
  Binding emojiValidatedBinding(
      Queue emojiValidatedQueue,
      TopicExchange emojiEventsExchange,
      EmojiValidationProperties properties) {
    return BindingBuilder.bind(emojiValidatedQueue)
        .to(emojiEventsExchange)
        .with(properties.routingKey());
  }
}
