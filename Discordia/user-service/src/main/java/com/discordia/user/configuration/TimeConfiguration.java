package com.discordia.user.configuration;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Proporciona el único reloj de aplicación, compartido por los flujos del servicio y en UTC. */
@Configuration
public class TimeConfiguration {
  /**
   * Expone la hora actual del sistema en UTC para los componentes que reciben Clock por inyección.
   *
   * @return reloj compartido; los tests unitarios pueden suministrar otro reloj al construir el
   *     componente
   */
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}
