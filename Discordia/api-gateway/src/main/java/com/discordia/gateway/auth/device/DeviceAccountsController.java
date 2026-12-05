package com.discordia.gateway.auth.device;

import com.discordia.gateway.auth.GoogleLoginRequest;
import com.discordia.gateway.auth.LoginRequest;
import com.discordia.gateway.auth.PinLoginRequest;
import com.discordia.gateway.auth.TwoFactorLoginRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping(DeviceCredentialTransport.PATH)
@ConditionalOnProperty(name = "ACCOUNT_SWITCHER_ENABLED", havingValue = "true")
class DeviceAccountsController {

  private final DeviceAccountSessionService sessions;
  private final DeviceAccountRemovalService removals;
  private final Clock clock;

  DeviceAccountsController(
      DeviceAccountSessionService sessions, DeviceAccountRemovalService removals, Clock clock) {
    this.sessions = sessions;
    this.removals = removals;
    this.clock = clock;
  }

  @PostMapping
  Mono<ResponseEntity<?>> create(ServerHttpRequest request) {
    var presented = DeviceCredentialTransport.presented(request);
    if (presented.credential().isPresent()) {
      return authenticated(presented, sessions::list);
    }
    return sessions
        .create()
        .map(
            issued ->
                presented.web()
                    ? cookieResponse(issued.credential(), issued.installation().expiresAt())
                        .body(sessions.empty(null))
                    : noStore(ResponseEntity.ok()).body(sessions.empty(issued.credential())));
  }

  @GetMapping("/accounts")
  Mono<ResponseEntity<?>> list(ServerHttpRequest request) {
    return authenticated(DeviceCredentialTransport.presented(request), sessions::list);
  }

  @PostMapping("/accounts/login")
  Mono<ResponseEntity<?>> login(
      ServerHttpRequest request,
      @RequestParam(required = false) String expectedUsername,
      @Valid @RequestBody LoginRequest body) {
    return authenticated(
        DeviceCredentialTransport.presented(request),
        id -> sessions.login(id, body, expectedUsername));
  }

  @PostMapping("/accounts/google")
  Mono<ResponseEntity<?>> google(
      ServerHttpRequest request,
      @RequestParam(required = false) String expectedUsername,
      @Valid @RequestBody GoogleLoginRequest body) {
    return authenticated(
        DeviceCredentialTransport.presented(request),
        id -> sessions.google(id, body.idToken(), expectedUsername));
  }

  @PostMapping("/accounts/pin")
  Mono<ResponseEntity<?>> pin(
      ServerHttpRequest request,
      @RequestParam(required = false) String expectedUsername,
      @Valid @RequestBody PinLoginRequest body) {
    return authenticated(
        DeviceCredentialTransport.presented(request),
        id -> sessions.pin(id, body, expectedUsername));
  }

  @PostMapping("/accounts/two-factor")
  Mono<ResponseEntity<?>> twoFactor(
      ServerHttpRequest request, @Valid @RequestBody TwoFactorLoginRequest body) {
    return authenticated(
        DeviceCredentialTransport.presented(request), id -> sessions.twoFactor(id, body));
  }

  @PostMapping("/accounts/{username}/refresh")
  Mono<ResponseEntity<?>> refresh(ServerHttpRequest request, @PathVariable String username) {
    return authenticated(
        DeviceCredentialTransport.presented(request), id -> sessions.refresh(id, username));
  }

  @DeleteMapping("/accounts/{username}")
  Mono<ResponseEntity<Void>> remove(ServerHttpRequest request, @PathVariable String username) {
    var presented = DeviceCredentialTransport.presented(request);
    return requiredCredential(presented)
        .flatMap(
            credential ->
                sessions
                    .resolve(credential)
                    .flatMap(installation -> removals.remove(installation.id(), username))
                    .thenReturn(
                        ResponseEntity.noContent()
                            .header(HttpHeaders.CACHE_CONTROL, "no-store")
                            .build()));
  }

  @ExceptionHandler(DeviceAccountException.class)
  ResponseEntity<?> rejected(DeviceAccountException error, ServerHttpRequest request) {
    var response = noStore(ResponseEntity.status(error.reason.status));
    if (error.reason == DeviceAccountException.Reason.DEVICE_SESSION_REQUIRED
        && request.getCookies().containsKey(DeviceCredentialTransport.WEB_COOKIE)) {
      response.header(
          HttpHeaders.SET_COOKIE,
          DeviceCredentialTransport.webCookie("", Duration.ZERO).toString());
    }
    return response.body(
        error.reason == DeviceAccountException.Reason.ACCOUNT_LIMIT_REACHED
            ? Map.of("error", error.getMessage(), "accountLimit", sessions.accountLimit())
            : Map.of("error", error.getMessage()));
  }

  private Mono<ResponseEntity<?>> authenticated(
      DeviceCredentialTransport.Presented presented, Function<UUID, ? extends Mono<?>> operation) {
    return requiredCredential(presented)
        .flatMap(
            credential ->
                sessions
                    .resolve(credential)
                    .flatMap(
                        installation ->
                            operation
                                .apply(installation.id())
                                .flatMap(
                                    body ->
                                        sessions
                                            .extend(installation.id())
                                            .map(
                                                extended ->
                                                    (presented.web()
                                                            ? cookieResponse(
                                                                credential, extended.expiresAt())
                                                            : noStore(ResponseEntity.ok()))
                                                        .body(body)))));
  }

  private static Mono<String> requiredCredential(DeviceCredentialTransport.Presented presented) {
    return Mono.justOrEmpty(presented.credential())
        .switchIfEmpty(Mono.error(DeviceAccountException.Reason.DEVICE_SESSION_REQUIRED::failure));
  }

  private ResponseEntity.BodyBuilder cookieResponse(String credential, Instant expiresAt) {
    Duration remaining = Duration.between(clock.instant(), expiresAt);
    return noStore(ResponseEntity.ok())
        .header(
            HttpHeaders.SET_COOKIE,
            DeviceCredentialTransport.webCookie(
                    credential, remaining.isNegative() ? Duration.ZERO : remaining)
                .toString());
  }

  private static ResponseEntity.BodyBuilder noStore(ResponseEntity.BodyBuilder response) {
    return response.header(HttpHeaders.CACHE_CONTROL, "no-store");
  }
}
