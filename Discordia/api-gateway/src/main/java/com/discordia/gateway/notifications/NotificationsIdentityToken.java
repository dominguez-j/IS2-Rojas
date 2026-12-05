package com.discordia.gateway.notifications;

import com.discordia.gateway.identity.CloudRunAudience;
import com.discordia.gateway.identity.ServiceIdentityToken;
import com.discordia.gateway.identity.ServiceIdentityTokenCache;
import java.net.URI;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
public class NotificationsIdentityToken {

  private final Mono<ServiceIdentityToken> identity;
  private final boolean enabled;

  public NotificationsIdentityToken(
      @Value("${NOTIFICATIONS_CLOUD_RUN_IAM_ENABLED:false}") boolean enabled,
      @Value("${NOTIFICATIONS_SERVICE_URI:http://notifications-service:8080}") URI target,
      ServiceIdentityTokenCache tokens) {
    this.enabled = enabled;
    identity = enabled ? tokens.get(CloudRunAudience.fromServiceOrigin(target)) : Mono.empty();
  }

  public boolean enabled() {
    return enabled;
  }

  public Mono<String> get() {
    return identity.map(ServiceIdentityToken::value);
  }
}
