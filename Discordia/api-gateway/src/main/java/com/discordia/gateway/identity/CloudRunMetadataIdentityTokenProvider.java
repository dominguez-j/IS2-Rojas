package com.discordia.gateway.identity;

import com.nimbusds.jwt.SignedJWT;
import java.text.ParseException;
import java.time.Duration;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/** Issues Google ID tokens using the service account attached to a Cloud Run instance. */
public final class CloudRunMetadataIdentityTokenProvider implements ServiceIdentityTokenProvider {

  private static final String METADATA_ORIGIN = "http://metadata.google.internal";
  private static final String METADATA_IDENTITY =
      "/computeMetadata/v1/instance/service-accounts/default/identity";

  private final WebClient metadata;

  public CloudRunMetadataIdentityTokenProvider() {
    this(WebClient.create(METADATA_ORIGIN));
  }

  CloudRunMetadataIdentityTokenProvider(WebClient metadata) {
    this.metadata = metadata;
  }

  @Override
  public Mono<ServiceIdentityToken> issue(String audience) {
    return metadata
        .get()
        .uri(
            builder ->
                builder
                    .path(METADATA_IDENTITY)
                    .queryParam("audience", "{audience}")
                    .build(audience))
        .header("Metadata-Flavor", "Google")
        .retrieve()
        .bodyToMono(String.class)
        .flatMap(body -> Mono.fromCallable(() -> parseToken(body)))
        .timeout(Duration.ofSeconds(5));
  }

  private static ServiceIdentityToken parseToken(String body) {
    try {
      var token = body.strip();
      var expiration = SignedJWT.parse(token).getJWTClaimsSet().getExpirationTime();
      if (expiration == null) {
        throw new IllegalStateException("Cloud Run identity token is missing an expiration");
      }
      return new ServiceIdentityToken(token, expiration.toInstant());
    } catch (ParseException invalidToken) {
      throw new IllegalStateException("Cloud Run returned an invalid identity token");
    }
  }
}
