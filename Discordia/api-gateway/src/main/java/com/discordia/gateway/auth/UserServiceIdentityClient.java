package com.discordia.gateway.auth;

import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.codec.DecodingException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

@Component
public class UserServiceIdentityClient implements IdentityClient {

  static final String INTERNAL_AUTHORIZATION_SCHEME = "Internal ";

  private final WebClient client;

  public UserServiceIdentityClient(
      WebClient.Builder builder,
      @Value("${USERS_IDENTITY_URI:${USERS_SERVICE_URI:http://users-service:80}}") String uri,
      @Value("${INTERNAL_IDENTITY_SECRET}") String internalIdentitySecret) {
    URI parsed = URI.create(uri);
    if (!isHttpOrigin(parsed)) {
      throw new IllegalArgumentException(
          "USERS_IDENTITY_URI debe ser un origen HTTP/HTTPS sin path, credenciales ni query");
    }
    if (internalIdentitySecret == null
        || internalIdentitySecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
      throw new IllegalArgumentException("INTERNAL_IDENTITY_SECRET debe tener al menos 32 bytes");
    }
    this.client =
        builder
            .baseUrl(parsed.toString())
            .defaultHeader(
                HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION_SCHEME + internalIdentitySecret)
            .build();
  }

  @Override
  public Mono<PasswordVerification> verify(String identifier, String password) {
    return client
        .post()
        .uri("/internal/identity/verify")
        .bodyValue(new IdentityVerificationRequest(identifier, password))
        .retrieve()
        .onStatus(
            status -> status.value() == 400 || status.value() == 401,
            response -> Mono.error(new InvalidCredentialsException()))
        .onStatus(
            HttpStatusCode::isError,
            response -> Mono.error(new IdentityServiceUnavailableException(null)))
        .bodyToMono(PasswordVerification.class)
        .switchIfEmpty(Mono.error(new IdentityServiceUnavailableException(null)))
        .timeout(Duration.ofSeconds(5))
        .onErrorMap(
            error ->
                error instanceof WebClientRequestException
                    || error instanceof WebClientResponseException
                    || error instanceof DecodingException
                    || error instanceof java.util.concurrent.TimeoutException,
            IdentityServiceUnavailableException::new);
  }

  @Override
  public Mono<VerifiedUser> verifyFederated(String provider, String idToken) {
    return client
        .post()
        .uri("/internal/identity/federated")
        .bodyValue(new FederatedIdentityVerificationRequest(provider, idToken))
        .retrieve()
        .onStatus(
            status -> status.value() == 400 || status.value() == 401,
            response -> Mono.error(new InvalidFederatedIdentityException()))
        .onStatus(
            status -> status.value() == 502,
            response -> Mono.error(new FederatedProviderUnavailableException(null)))
        .onStatus(
            HttpStatusCode::isError,
            response -> Mono.error(new IdentityServiceUnavailableException(null)))
        .bodyToMono(VerifiedUser.class)
        .switchIfEmpty(Mono.error(new IdentityServiceUnavailableException(null)))
        .timeout(Duration.ofSeconds(5))
        .onErrorMap(
            error ->
                error instanceof WebClientRequestException
                    || error instanceof WebClientResponseException
                    || error instanceof DecodingException
                    || error instanceof java.util.concurrent.TimeoutException,
            IdentityServiceUnavailableException::new);
  }

  @Override
  public Mono<VerifiedUser> verifyPin(String deviceId, String deviceSecret, String pin) {
    return client
        .post()
        .uri("/internal/identity/pin")
        .bodyValue(new PinVerificationRequest(deviceId, deviceSecret, pin))
        .retrieve()
        .onStatus(
            status -> status.value() == 400 || status.value() == 401 || status.value() == 422,
            response -> Mono.error(new InvalidCredentialsException()))
        .onStatus(
            status -> status.value() == 423,
            response ->
                Mono.error(
                    new PinLockedException(
                        response.headers().asHttpHeaders().getFirst(HttpHeaders.RETRY_AFTER))))
        .onStatus(
            HttpStatusCode::isError,
            response -> Mono.error(new IdentityServiceUnavailableException(null)))
        .bodyToMono(VerifiedUser.class)
        .switchIfEmpty(Mono.error(new IdentityServiceUnavailableException(null)))
        .timeout(Duration.ofSeconds(5))
        .onErrorMap(
            error ->
                error instanceof WebClientRequestException
                    || error instanceof WebClientResponseException
                    || error instanceof DecodingException
                    || error instanceof java.util.concurrent.TimeoutException,
            IdentityServiceUnavailableException::new);
  }

  /**
   * Un código incorrecto llega como 400 (o 422 si no tiene un formato posible). El 401 de
   * users-service en esta ruta significa credencial interna inválida, un error de configuración.
   */
  @Override
  public Mono<TwoFactorVerification> verifyTwoFactor(String username, String code) {
    return client
        .post()
        .uri("/internal/identity/two-factor")
        .bodyValue(new TwoFactorVerificationRequest(username, code))
        .retrieve()
        .onStatus(
            status -> status.value() == 400 || status.value() == 422,
            response -> Mono.error(new InvalidTwoFactorCodeException()))
        .onStatus(
            HttpStatusCode::isError,
            response -> Mono.error(new IdentityServiceUnavailableException(null)))
        .bodyToMono(TwoFactorVerification.class)
        .switchIfEmpty(Mono.error(new IdentityServiceUnavailableException(null)))
        .timeout(Duration.ofSeconds(5))
        .onErrorMap(
            error ->
                error instanceof WebClientRequestException
                    || error instanceof WebClientResponseException
                    || error instanceof DecodingException
                    || error instanceof java.util.concurrent.TimeoutException,
            IdentityServiceUnavailableException::new);
  }

  private boolean isHttpOrigin(URI uri) {
    return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
        && uri.getHost() != null
        && uri.getRawUserInfo() == null
        && (uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath()))
        && uri.getRawQuery() == null
        && uri.getRawFragment() == null;
  }

  private record IdentityVerificationRequest(String identifier, String password) {}

  private record FederatedIdentityVerificationRequest(String provider, String idToken) {}

  private record PinVerificationRequest(String deviceId, String deviceSecret, String pin) {}

  private record TwoFactorVerificationRequest(String username, String code) {
    @Override
    public String toString() {
      return "TwoFactorVerificationRequest[username=" + username + "]";
    }
  }
}
