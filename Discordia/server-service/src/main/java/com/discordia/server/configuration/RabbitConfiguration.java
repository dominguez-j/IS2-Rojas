package com.discordia.server.configuration;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfiguration {
  @Bean
  TopicExchange serverEventsExchange(ServerEventsProperties events) {
    return new TopicExchange(events.exchange(), true, false);
  }
}
