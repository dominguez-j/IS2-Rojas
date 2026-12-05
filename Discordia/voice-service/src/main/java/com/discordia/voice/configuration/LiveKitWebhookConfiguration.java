package com.discordia.voice.configuration;

import io.livekit.server.WebhookReceiver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class LiveKitWebhookConfiguration {

  /** Valida la firma de los webhooks con la API key y el secret del proyecto de LiveKit. */
  @Bean
  WebhookReceiver liveKitWebhookReceiver(
      @Value("${livekit.api-key}") String apiKey, @Value("${livekit.api-secret}") String secret) {
    return new WebhookReceiver(apiKey, secret);
  }
}
