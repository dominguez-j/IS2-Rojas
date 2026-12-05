package com.discordia.user.configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.discordia.user.application.command.createprofile.CreateUserProfileCommandHandler;
import com.discordia.user.application.port.out.PasswordHasher;
import com.discordia.user.application.port.out.UserRepositoryPort;
import java.time.Clock;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Evita que la configuración de perfiles vuelva a duplicar el reloj compartido del servicio. */
class TimeConfigurationTest {
  @Test
  void profileConfigurationUsesOneSharedUtcClockWithoutParameterNameOrQualifier() {
    new ApplicationContextRunner()
        .withUserConfiguration(TimeConfiguration.class, ProfileConfiguration.class)
        .withBean(UserRepositoryPort.class, () -> mock(UserRepositoryPort.class))
        .withBean(PasswordHasher.class, () -> mock(PasswordHasher.class))
        .withBean(
            CreateUserProfileCommandHandler.class,
            () -> mock(CreateUserProfileCommandHandler.class))
        .withBean(ApplicationTimeConsumer.class)
        .run(
            context -> {
              assertThat(context).hasNotFailed().hasSingleBean(Clock.class);
              Clock sharedApplicationClock = context.getBean(Clock.class);
              assertThat(sharedApplicationClock.getZone()).isEqualTo(ZoneOffset.UTC);
              assertThat(context.getBean(ApplicationTimeConsumer.class).applicationClock())
                  .isSameAs(sharedApplicationClock);
            });
  }

  record ApplicationTimeConsumer(Clock applicationClock) {}
}
