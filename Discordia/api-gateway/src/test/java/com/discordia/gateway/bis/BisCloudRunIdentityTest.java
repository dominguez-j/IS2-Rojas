package com.discordia.gateway.bis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.gateway.identity.ServiceIdentityToken;
import com.discordia.gateway.identity.ServiceIdentityTokenCache;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

class BisCloudRunIdentityTest {
  private final ServiceIdentityTokenCache cache = mock(ServiceIdentityTokenCache.class);

  @Test
  void requestsIdentityForTheFilesServiceOrigin() {
    var audience = "https://files-service.example";
    when(cache.get(audience))
        .thenReturn(
            Mono.just(new ServiceIdentityToken("files-token", Instant.now().plusSeconds(600))));

    var identity = new BisCloudRunIdentity(true, URI.create(audience + "/"), cache);

    assertThat(identity.enabled()).isTrue();
    assertThat(identity.get().block(Duration.ofSeconds(1))).isEqualTo("files-token");
    verify(cache).get(audience);
  }

  @Test
  void skipsIdentityWhenRouteIsDisabled() {
    var identity = new BisCloudRunIdentity(false, URI.create("http://bis:8080"), cache);

    assertThat(identity.enabled()).isFalse();
    assertThat(identity.get().block(Duration.ofSeconds(1))).isNull();
    verifyNoInteractions(cache);
  }
}
