package com.discordia.gateway.notifications;

import com.discordia.gateway.auth.device.LinkedDeviceSessions;
import com.discordia.gateway.identity.ServiceIdentityIssuanceException;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

@Component
public class NotificationsCloudRunAuthGatewayFilterFactory
    extends AbstractGatewayFilterFactory<NotificationsCloudRunAuthGatewayFilterFactory.Config> {

  private static final Logger log =
      LoggerFactory.getLogger(NotificationsCloudRunAuthGatewayFilterFactory.class);
  private static final String IAM_HEADER = "X-Serverless-Authorization";
  private static final String REQUEST_ID_HEADER = "X-Request-Id";
  private static final String USERNAME_HEADER = "X-Discordia-Username";
  private static final String SESSION_HEADER = "X-Discordia-Session-Id";
  private static final String INSTALLATION_HEADER = "X-Discordia-Installation-Id";

  private final NotificationsIdentityToken identity;

  public NotificationsCloudRunAuthGatewayFilterFactory(NotificationsIdentityToken identity) {
    super(Config.class);
    this.identity = identity;
  }

  @Override
  public GatewayFilter apply(Config config) {
    return (exchange, chain) ->
        exchange
            .getPrincipal()
            .ofType(JwtAuthenticationToken.class)
            .map(Optional::of)
            .defaultIfEmpty(Optional.empty())
            .flatMap(
                principal -> {
                  var requestId = UUID.randomUUID().toString();
                  var method =
                      switch (exchange.getRequest().getMethod().name()) {
                        case "GET", "HEAD", "OPTIONS", "PUT", "POST", "PATCH", "DELETE" ->
                            exchange.getRequest().getMethod().name();
                        default -> "OTHER";
                      };
                  var request =
                      exchange
                          .getRequest()
                          .mutate()
                          .headers(
                              headers -> {
                                headers.remove(IAM_HEADER);
                                headers.remove(HttpHeaders.AUTHORIZATION);
                                headers.remove(USERNAME_HEADER);
                                headers.remove(SESSION_HEADER);
                                headers.remove(INSTALLATION_HEADER);
                                principal.ifPresent(
                                    authentication -> {
                                      var jwt = authentication.getToken();
                                      headers.set(USERNAME_HEADER, jwt.getSubject());
                                      headers.set(SESSION_HEADER, jwt.getClaimAsString("sid"));
                                      if (LinkedDeviceSessions.MODE.equals(
                                          jwt.getClaimAsString(LinkedDeviceSessions.MODE_CLAIM))) {
                                        var installation =
                                            jwt.getClaimAsString(
                                                LinkedDeviceSessions.INSTALLATION_CLAIM);
                                        if (installation != null) {
                                          headers.set(INSTALLATION_HEADER, installation);
                                        }
                                      }
                                    });
                                headers.set(REQUEST_ID_HEADER, requestId);
                              });

                  log.atTrace()
                      .addKeyValue("event.action", "notifications.proxy.started")
                      .addKeyValue("request_id", requestId)
                      .addKeyValue("http.request.method", method)
                      .log("Started forwarding a request to Notifications Service");

                  var forwarded =
                      identity.enabled()
                          ? identity
                              .get()
                              .filter(token -> !token.isBlank())
                              .switchIfEmpty(
                                  Mono.error(new IllegalStateException("Empty service identity")))
                              .onErrorMap(error -> identityUnavailable(requestId, error))
                              .flatMap(
                                  token ->
                                      chain.filter(
                                          exchange
                                              .mutate()
                                              .request(
                                                  request
                                                      .headers(
                                                          headers ->
                                                              headers.set(
                                                                  IAM_HEADER, "Bearer " + token))
                                                      .build())
                                              .build()))
                          : chain.filter(exchange.mutate().request(request.build()).build());

                  return forwarded
                      .doOnSuccess(
                          ignored -> {
                            var status = exchange.getResponse().getStatusCode();
                            int code = status == null ? 200 : status.value();
                            (code >= 500 ? log.atWarn() : log.atInfo())
                                .addKeyValue("event.action", "notifications.proxy.completed")
                                .addKeyValue(
                                    "event.outcome",
                                    code >= 500
                                        ? "technical_failure"
                                        : code >= 400 ? "rejected" : "success")
                                .addKeyValue("request_id", requestId)
                                .addKeyValue("http.request.method", method)
                                .addKeyValue("http.response.status_code", code)
                                .log("Notifications Service returned an HTTP response");
                          })
                      .doOnError(
                          error -> {
                            if (!(error instanceof IdentityUnavailable)) {
                              log.atWarn()
                                  .addKeyValue("event.action", "notifications.proxy.failed")
                                  .addKeyValue("event.outcome", "technical_failure")
                                  .addKeyValue("request_id", requestId)
                                  .addKeyValue("error.type", error.getClass().getSimpleName())
                                  .log("Could not forward request to Notifications Service");
                            }
                          });
                });
  }

  private IdentityUnavailable identityUnavailable(String requestId, Throwable error) {
    var event =
        log.atWarn()
            .addKeyValue("event.action", "notifications.proxy.identity_unavailable")
            .addKeyValue("event.outcome", "technical_failure")
            .addKeyValue("request_id", requestId)
            .addKeyValue("error.type", error.getClass().getSimpleName());
    if (error instanceof ServiceIdentityIssuanceException failure) {
      event.addKeyValue("identity.stage", failure.stage().name());
    }
    event.log("Cloud Run identity for Notifications Service could not be obtained");
    return new IdentityUnavailable();
  }

  private static final class IdentityUnavailable extends ResponseStatusException {
    IdentityUnavailable() {
      super(HttpStatus.SERVICE_UNAVAILABLE, "Notifications service identity is unavailable");
    }
  }

  public static class Config {}
}
