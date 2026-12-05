package com.discordia.server.configuration;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Exchanges de BIS y colas propias de íconos de servidor, cada una con su DLQ. Declarar los
 * exchanges con los mismos parámetros es idempotente y deja arrancar este servicio aunque BIS no
 * los haya creado; un pedido de baja que no encuentra la cola de BIS vuelve como no ruteado y el
 * outbox lo reintenta. Un mensaje que no se puede procesar va a la DLQ.
 */
@Configuration
@ConditionalOnProperty(name = "server-icons.messaging.listener-enabled", havingValue = "true")
public class ServerIconMessagingConfiguration {

  @Bean
  Declarables serverIconDeclarables(ServerIconMessagingProperties properties) {
    var events = new TopicExchange(properties.eventsExchange(), true, false);
    var commands = new TopicExchange(properties.commandsExchange(), true, false);
    var validation = queue(properties.validationQueue());
    var thumbnail = queue(properties.thumbnailQueue());
    var deletion = queue(properties.deletionQueue());
    return new Declarables(
        events,
        commands,
        validation,
        deadLetterQueue(properties.validationQueue()),
        thumbnail,
        deadLetterQueue(properties.thumbnailQueue()),
        deletion,
        deadLetterQueue(properties.deletionQueue()),
        bind(validation, events, properties.validatedRoutingKey()),
        bind(thumbnail, events, properties.thumbnailRoutingKey()),
        bind(deletion, events, properties.deletedRoutingKey()));
  }

  private static Queue queue(String name) {
    return QueueBuilder.durable(name)
        .deadLetterExchange("")
        .deadLetterRoutingKey(ServerIconMessagingProperties.deadLetter(name))
        .build();
  }

  private static Queue deadLetterQueue(String name) {
    return QueueBuilder.durable(ServerIconMessagingProperties.deadLetter(name)).build();
  }

  private static Binding bind(Queue queue, TopicExchange exchange, String routingKey) {
    return BindingBuilder.bind(queue).to(exchange).with(routingKey);
  }
}
