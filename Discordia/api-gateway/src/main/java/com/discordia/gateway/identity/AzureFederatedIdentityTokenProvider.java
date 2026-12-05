package com.discordia.gateway.identity;

import com.discordia.gateway.identity.ServiceIdentityIssuanceException.Stage;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

/** Exchanges an Azure Container Apps managed identity for a Google service account ID token. */
public final class AzureFederatedIdentityTokenProvider implements ServiceIdentityTokenProvider {
  private static final URI GOOGLE_STS = URI.create("https://sts.googleapis.com/v1/token");
  private static final String GOOGLE_IAM = "https://iamcredentials.googleapis.com";
  private static final Duration STEP_TIMEOUT = Duration.ofSeconds(3);
  private final WebClient client;
  private final URI sourceUri;
  private final String identityHeader;
  private final String providerAudience;
  private final URI targetUri;

  public AzureFederatedIdentityTokenProvider(
      WebClient client,
      URI identityEndpoint,
      String identityHeader,
      String managedIdentityClientId,
      String tokenResource,
      String providerResource,
      String serviceAccount) {
    this.client = client;
    this.identityHeader = identityHeader;
    sourceUri =
        UriComponentsBuilder.fromUriString(identityEndpoint.toString())
            .queryParam("api-version", "2019-08-01")
            .queryParam("resource", "{resource}")
            .queryParam("client_id", "{clientId}")
            .encode()
            .buildAndExpand(tokenResource, managedIdentityClientId)
            .toUri();
    providerAudience = "//iam.googleapis.com/" + providerResource;
    targetUri =
        UriComponentsBuilder.fromUriString(GOOGLE_IAM)
            .path("/v1/projects/-/serviceAccounts/{account}:generateIdToken")
            .buildAndExpand(serviceAccount)
            .toUri();
  }

  @Override
  public Mono<ServiceIdentityToken> issue(String audience) {
    return Mono.defer(this::sourceToken)
        .flatMap(this::exchangeToken)
        .flatMap(accessToken -> generateIdToken(accessToken, audience));
  }

  private Mono<String> sourceToken() {
    return require(
        client
            .get()
            .uri(sourceUri)
            .header("X-IDENTITY-HEADER", identityHeader)
            .retrieve()
            .bodyToMono(AccessToken.class)
            .mapNotNull(AccessToken::value)
            .filter(value -> !value.isBlank()),
        Stage.SOURCE_IDENTITY);
  }

  private Mono<String> exchangeToken(String sourceToken) {
    return require(
        client
            .post()
            .uri(GOOGLE_STS)
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(
                Map.of(
                    "audience", providerAudience,
                    "grantType", "urn:ietf:params:oauth:grant-type:token-exchange",
                    "requestedTokenType", "urn:ietf:params:oauth:token-type:access_token",
                    "scope", "https://www.googleapis.com/auth/cloud-platform",
                    "subjectTokenType", "urn:ietf:params:oauth:token-type:jwt",
                    "subjectToken", sourceToken))
            .retrieve()
            .bodyToMono(AccessToken.class)
            .mapNotNull(AccessToken::value)
            .filter(value -> !value.isBlank()),
        Stage.TOKEN_EXCHANGE);
  }

  private Mono<ServiceIdentityToken> generateIdToken(String accessToken, String audience) {
    return require(
        client
            .post()
            .uri(targetUri)
            .headers(headers -> headers.setBearerAuth(accessToken))
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of("audience", audience, "includeEmail", true))
            .retrieve()
            .bodyToMono(IdentityToken.class)
            .mapNotNull(IdentityToken::token)
            .flatMap(token -> Mono.fromCallable(() -> readToken(token, audience))),
        Stage.TARGET_IDENTITY);
  }

  private static ServiceIdentityToken readToken(String value, String audience)
      throws ParseException {
    var claims = SignedJWT.parse(value).getJWTClaimsSet();
    var expiration = claims.getExpirationTime();
    if (!claims.getAudience().equals(List.of(audience))
        || expiration == null
        || !expiration.toInstant().isAfter(Instant.now())) {
      throw new ServiceIdentityIssuanceException(Stage.TARGET_IDENTITY);
    }
    return new ServiceIdentityToken(value, expiration.toInstant());
  }

  private static <T> Mono<T> require(Mono<T> request, Stage stage) {
    return request
        .timeout(STEP_TIMEOUT)
        .onErrorMap(error -> new ServiceIdentityIssuanceException(stage))
        .switchIfEmpty(Mono.error(() -> new ServiceIdentityIssuanceException(stage)));
  }

  private record AccessToken(@JsonProperty("access_token") String value) {}

  private record IdentityToken(String token) {}
}
