package com.discordia.voice.configuration;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfiguration {

  /**
   * Reloj del sistema en UTC. Los casos de uso lo reciben para poder controlar el tiempo en tests.
   */
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}
