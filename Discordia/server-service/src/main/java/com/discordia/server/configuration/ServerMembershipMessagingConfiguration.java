package com.discordia.server.configuration;

import com.discordia.server.adapter.messaging.contract.ServerMembershipContract;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ServerMembershipMessagingConfiguration {
  @Bean
  Declarables serverMembershipTopology(ServerMembershipProperties properties) {
    var exchange = new TopicExchange(properties.requestsExchange(), true, false);
    var queue = new Queue(properties.queue(), true, false, false);
    var binding =
        new Binding(
            queue.getName(),
            Binding.DestinationType.QUEUE,
            exchange.getName(),
            ServerMembershipContract.REQUEST_ROUTING_KEY,
            null);
    return new Declarables(exchange, queue, binding);
  }

  @Bean
  SimpleRabbitListenerContainerFactory serverMembershipListenerFactory(
      SimpleRabbitListenerContainerFactoryConfigurer configurer,
      ConnectionFactory connectionFactory) {
    var factory = new SimpleRabbitListenerContainerFactory();
    configurer.configure(factory, connectionFactory);
    factory.setDefaultRequeueRejected(false);
    factory.setPrefetchCount(4);
    return factory;
  }
}
