package com.discordia.gateway.auth;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SessionRevocationConfiguration {
  @Bean
  @ConditionalOnProperty(name = "ACCOUNT_SWITCHER_ENABLED", havingValue = "true")
  Queue nsSessionRevokedConfirmationQueue(
      @Value(
              "${SESSION_REVOKED_NS_CONFIRMATION_QUEUE:gateway.auth.session.revocation-applied.ns.v1}")
          String name) {
    return new Queue(name, true);
  }

  @Bean
  @ConditionalOnProperty(name = "ACCOUNT_SWITCHER_ENABLED", havingValue = "true")
  DirectExchange nsSessionRevokedConfirmationExchange(
      @Value("${SESSION_REVOKED_NS_CONFIRMATION_EXCHANGE:auth.session.revocation-applied.ns.v1}")
          String name) {
    return new DirectExchange(name, true, false);
  }

  @Bean
  @ConditionalOnProperty(name = "ACCOUNT_SWITCHER_ENABLED", havingValue = "true")
  Binding nsSessionRevokedConfirmationBinding(
      Queue nsSessionRevokedConfirmationQueue,
      DirectExchange nsSessionRevokedConfirmationExchange) {
    return BindingBuilder.bind(nsSessionRevokedConfirmationQueue)
        .to(nsSessionRevokedConfirmationExchange)
        .with("applied");
  }

  @Bean
  FanoutExchange sessionRevokedExchange(
      @Value("${SESSION_REVOKED_EXCHANGE:auth.session.revoked.v1}") String exchange) {
    return new FanoutExchange(exchange, true, false);
  }

  @Bean
  TopicExchange sessionsExchange(
      @Value("${sessions.exchange:notifications.commands}") String exchange) {
    return new TopicExchange(exchange, true, false);
  }

  @Bean
  Queue sessionRevocationQueue(
      @Value("${sessions.revoke-queue:gateway.auth.sessions.revoke.v2}") String queue) {
    return new Queue(queue, true);
  }

  @Bean
  Binding sessionRevocationBinding(
      Queue sessionRevocationQueue,
      TopicExchange sessionsExchange,
      @Value("${sessions.revoke-routing-key:auth.sessions.revoke.v2}") String routingKey) {
    return BindingBuilder.bind(sessionRevocationQueue).to(sessionsExchange).with(routingKey);
  }
}
