package com.discordia.user.configuration;

import com.discordia.user.configuration.secrets.RabbitSecretVault;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfiguration {
  @Bean
  TopicExchange userEventsExchange(@Value("${USER_EVENTS_EXCHANGE:users.events}") String name) {
    return new TopicExchange(name, true, false);
  }

  @Bean
  TopicExchange notificationsExchange(RabbitSecretVault secrets) {
    return new TopicExchange(secrets.outboxExchange(), true, false);
  }
}
