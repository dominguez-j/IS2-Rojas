package com.discordia.gateway.bis;

import com.discordia.gateway.identity.CloudRunAudience;
import com.discordia.gateway.identity.ServiceIdentityToken;
import com.discordia.gateway.identity.ServiceIdentityTokenCache;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
class BisCloudRunIdentity {

  private final boolean enabled;
  private final Mono<String> token;

  BisCloudRunIdentity(
      @Value("${BIS_DOWNLOAD_ROUTE_ENABLED:false}") boolean enabled,
      @Value("${BIS_SERVICE_URI:http://bis:8080}") URI target,
      ServiceIdentityTokenCache tokens) {
    this.enabled = enabled;
    token =
        enabled
            ? tokens
                .get(CloudRunAudience.fromServiceOrigin(target))
                .map(ServiceIdentityToken::value)
            : Mono.empty();
  }

  boolean enabled() {
    return enabled;
  }

  Mono<String> get() {
    return token;
  }
}
