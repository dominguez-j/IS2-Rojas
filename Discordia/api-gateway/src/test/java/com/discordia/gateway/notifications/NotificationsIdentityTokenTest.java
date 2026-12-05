package com.discordia.gateway.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.gateway.identity.ServiceIdentityToken;
import com.discordia.gateway.identity.ServiceIdentityTokenCache;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import reactor.core.publisher.Mono;

class NotificationsIdentityTokenTest {
  private static final String NS = "https://notifications-service.example";

  @Test
  void springWiresAnInjectedProviderAndObtainsTheTokenLazily() {
    var calls = new AtomicInteger();
    var cache =
        new ServiceIdentityTokenCache(
            audience -> {
              calls.incrementAndGet();
              assertThat(audience).isEqualTo(NS);
              return Mono.just(
                  new ServiceIdentityToken("synthetic-id-token", Instant.now().plusSeconds(600)));
            });

    new ApplicationContextRunner()
        .withUserConfiguration(NotificationsIdentityToken.class)
        .withBean(ServiceIdentityTokenCache.class, () -> cache)
        .withPropertyValues(
            "NOTIFICATIONS_CLOUD_RUN_IAM_ENABLED=true", "NOTIFICATIONS_SERVICE_URI=" + NS + "/")
        .run(
            context -> {
              assertThat(context).hasSingleBean(NotificationsIdentityToken.class);
              var identity = context.getBean(NotificationsIdentityToken.class);
              assertThat(identity.enabled()).isTrue();
              assertThat(calls).hasValue(0);
              assertThat(identity.get().block(Duration.ofSeconds(5)))
                  .isEqualTo("synthetic-id-token");
              assertThat(calls).hasValue(1);
            });
  }

  @Test
  void localModeSkipsTheProviderAndDoesNotRequireAnHttpsOrigin() {
    var cache =
        new ServiceIdentityTokenCache(
            audience -> {
              throw new AssertionError("The local route must never request a service token");
            });
    var local = URI.create("http://notifications-service:8080");
    var identity = new NotificationsIdentityToken(false, local, cache);

    assertThat(identity.enabled()).isFalse();
    assertThat(identity.get().block(Duration.ofSeconds(5))).isNull();
    for (var invalid :
        new String[] {
          local.toString(),
          NS + "/path",
          NS + "?query",
          NS + "#fragment",
          "https://caller@notifications-service.example"
        }) {
      assertThatThrownBy(() -> new NotificationsIdentityToken(true, URI.create(invalid), cache))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }
}
