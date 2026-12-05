package com.discordia.gateway.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

class CloudRunMetadataIdentityTokenProviderTest {

  private static final String NS = "https://notifications-service.example";

  @Test
  void requestsAnIdTokenForTheAudienceWithTheMetadataHeader() throws Exception {
    var expiry = Instant.parse("2026-11-20T13:00:00Z");
    var jwt = signed(new JWTClaimsSet.Builder().expirationTime(Date.from(expiry)).build());
    var calls = new AtomicInteger();
    var metadata =
        WebClient.builder()
            .baseUrl("http://metadata.example")
            .exchangeFunction(
                request -> {
                  calls.incrementAndGet();
                  assertThat(request.method()).isEqualTo(HttpMethod.GET);
                  assertThat(request.url().getPath())
                      .isEqualTo("/computeMetadata/v1/instance/service-accounts/default/identity");
                  assertThat(request.url().getQuery()).isEqualTo("audience=" + NS);
                  assertThat(request.headers().getFirst("Metadata-Flavor")).isEqualTo("Google");
                  return Mono.just(ClientResponse.create(HttpStatus.OK).body(" " + jwt).build());
                })
            .build();
    var response = new CloudRunMetadataIdentityTokenProvider(metadata).issue(NS);
    assertThat(calls).hasValue(0);

    assertThat(response.block(Duration.ofSeconds(5)))
        .isEqualTo(new ServiceIdentityToken(jwt, expiry));
    assertThat(calls).hasValue(1);
  }

  @Test
  void rejectsInvalidJwtAndJwtWithoutExpiration() throws Exception {
    for (var body : new String[] {"invalid-jwt", signed(new JWTClaimsSet.Builder().build())}) {
      var metadata =
          WebClient.builder()
              .baseUrl("http://metadata.example")
              .exchangeFunction(
                  request -> Mono.just(ClientResponse.create(HttpStatus.OK).body(body).build()))
              .build();
      assertThatThrownBy(
              () ->
                  new CloudRunMetadataIdentityTokenProvider(metadata)
                      .issue(NS)
                      .block(Duration.ofSeconds(5)))
          .isInstanceOf(IllegalStateException.class);
    }
  }

  private String signed(JWTClaimsSet claims) throws Exception {
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
    jwt.sign(new MACSigner(new byte[32]));
    return jwt.serialize();
  }
}
