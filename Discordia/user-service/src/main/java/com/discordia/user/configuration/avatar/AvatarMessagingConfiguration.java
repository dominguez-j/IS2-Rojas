package com.discordia.user.configuration.avatar;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.configuration.secrets.AvatarConfigVault;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.*;

@Configuration
@RequiredArgsConstructor
public class AvatarMessagingConfiguration {
  private final AvatarConfigVault secrets;

  @Bean
  TopicExchange avatarEventsExchange() {
    return new TopicExchange(secrets.eventsExchange(), true, false);
  }

  @Bean
  TopicExchange avatarCommandsExchange() {
    return new TopicExchange(secrets.commandsExchange(), true, false);
  }

  @Bean
  TopicExchange avatarDeadLetterExchange() {
    return new TopicExchange(secrets.deadLetterExchange(), true, false);
  }

  @Bean
  Queue avatarValidationQueue() {
    return QueueBuilder.durable(secrets.validationQueue())
        .deadLetterExchange(secrets.deadLetterExchange())
        .deadLetterRoutingKey(secrets.validationQueue() + DEAD_ROUTING_SUFFIX)
        .build();
  }

  @Bean
  Queue avatarValidationDeadLetterQueue() {
    return QueueBuilder.durable(secrets.validationQueue() + DLQ_SUFFIX).build();
  }

  @Bean
  Binding avatarValidationBinding(
      @Qualifier("avatarValidationQueue") Queue queue,
      @Qualifier("avatarEventsExchange") TopicExchange exchange) {
    return BindingBuilder.bind(queue).to(exchange).with(secrets.validationRoutingKey());
  }

  @Bean
  Binding avatarDeadLetterBinding(
      @Qualifier("avatarValidationDeadLetterQueue") Queue queue,
      @Qualifier("avatarDeadLetterExchange") TopicExchange exchange) {
    return BindingBuilder.bind(queue)
        .to(exchange)
        .with(secrets.validationQueue() + DEAD_ROUTING_SUFFIX);
  }

  @Bean
  SimpleRabbitListenerContainerFactory avatarListenerFactory(
      SimpleRabbitListenerContainerFactoryConfigurer configurer,
      ConnectionFactory connectionFactory) {
    var factory = new SimpleRabbitListenerContainerFactory();
    configurer.configure(factory, connectionFactory);
    factory.setAcknowledgeMode(AcknowledgeMode.AUTO);
    factory.setDefaultRequeueRejected(false);
    factory.setAdviceChain(
        RetryInterceptorBuilder.stateless()
            .maxRetries(2)
            .backOffOptions(500, 2, 2000)
            .recoverer(new RejectAndDontRequeueRecoverer())
            .build());
    return factory;
  }

  @Bean
  Queue avatarDeletionQueue() {
    return QueueBuilder.durable(secrets.deletionQueue())
        .deadLetterExchange(secrets.deadLetterExchange())
        .deadLetterRoutingKey(secrets.deletionQueue() + DEAD_ROUTING_SUFFIX)
        .build();
  }

  @Bean
  Queue avatarDeletionDeadLetterQueue() {
    return QueueBuilder.durable(secrets.deletionQueue() + DLQ_SUFFIX).build();
  }

  @Bean
  Binding avatarDeletionBinding(
      @Qualifier("avatarDeletionQueue") Queue queue,
      @Qualifier("avatarEventsExchange") TopicExchange exchange) {
    return BindingBuilder.bind(queue).to(exchange).with(secrets.deletionRoutingKey());
  }

  @Bean
  Binding avatarDeletionDeadLetterBinding(
      @Qualifier("avatarDeletionDeadLetterQueue") Queue queue,
      @Qualifier("avatarDeadLetterExchange") TopicExchange exchange) {
    return BindingBuilder.bind(queue)
        .to(exchange)
        .with(secrets.deletionQueue() + DEAD_ROUTING_SUFFIX);
  }

  @Bean
  Queue avatarThumbnailQueue() {
    return QueueBuilder.durable(secrets.thumbnailQueue())
        .deadLetterExchange(secrets.deadLetterExchange())
        .deadLetterRoutingKey(secrets.thumbnailQueue() + DEAD_ROUTING_SUFFIX)
        .build();
  }

  @Bean
  Queue avatarThumbnailDeadLetterQueue() {
    return QueueBuilder.durable(secrets.thumbnailQueue() + DLQ_SUFFIX).build();
  }

  @Bean
  Binding avatarThumbnailBinding(
      @Qualifier("avatarThumbnailQueue") Queue queue,
      @Qualifier("avatarEventsExchange") TopicExchange exchange) {
    return BindingBuilder.bind(queue).to(exchange).with(secrets.thumbnailRoutingKey());
  }

  @Bean
  Binding avatarThumbnailDeadLetterBinding(
      @Qualifier("avatarThumbnailDeadLetterQueue") Queue queue,
      @Qualifier("avatarDeadLetterExchange") TopicExchange exchange) {
    return BindingBuilder.bind(queue)
        .to(exchange)
        .with(secrets.thumbnailQueue() + DEAD_ROUTING_SUFFIX);
  }
}
