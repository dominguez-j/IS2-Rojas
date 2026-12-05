package com.discordia.voice.configuration;

import com.discordia.voice.adapter.out.messaging.RabbitVoiceEventsPublisher;
import com.discordia.voice.application.port.out.PrivateCallEventsPort;
import com.discordia.voice.application.port.out.VoiceRoomEventsPort;
import java.time.Clock;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/**
 * Avisos de voice por LavinMQ. Con {@code VOICE_EVENTS_ENABLED=false} (predeterminado) no se usa el
 * broker, así el servicio arranca igual en un entorno sin LavinMQ configurado.
 */
@Configuration
public class VoiceEventsConfiguration {

  private static final String ENABLED = "voice.events.enabled";

  @Bean
  @ConditionalOnProperty(name = ENABLED, havingValue = "true")
  TopicExchange voiceEventsExchange(@Value("${voice.events.exchange}") String name) {
    // Durable y sin auto-delete: messaging declara el mismo exchange al enlazar sus colas.
    return new TopicExchange(name, true, false);
  }

  @Bean
  @ConditionalOnProperty(name = ENABLED, havingValue = "true")
  RabbitVoiceEventsPublisher rabbitVoiceEvents(
      RabbitTemplate rabbit,
      ObjectMapper json,
      TopicExchange voiceEventsExchange,
      Clock clock,
      @Value("${voice.events.call-push-enabled}") boolean callPushEnabled) {
    return new RabbitVoiceEventsPublisher(
        rabbit, json, voiceEventsExchange, clock, callPushEnabled);
  }

  @Bean
  @ConditionalOnProperty(name = ENABLED, havingValue = "false", matchIfMissing = true)
  PrivateCallEventsPort disabledPrivateCallEvents() {
    return call -> {};
  }

  @Bean
  @ConditionalOnProperty(name = ENABLED, havingValue = "false", matchIfMissing = true)
  VoiceRoomEventsPort disabledVoiceRoomEvents() {
    return (serverId, channelId) -> {};
  }
}
