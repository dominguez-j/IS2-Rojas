package com.discordia.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;

import com.discordia.gateway.TestJwtKeys;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import reactor.core.publisher.Mono;

@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "server.shutdown=immediate"
    })
class RateLimitRouteTest {

  @DynamicPropertySource
  static void jwtKeys(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
  }

  @LocalServerPort private int port;

  @MockitoSpyBean private RedisRateLimiter redisRateLimiter;

  @MockitoBean private ReactiveStringRedisTemplate redisTemplate;

  private final HttpClient httpClient = HttpClient.newHttpClient();

  @Test
  void cuotaAgotadaDevuelve429EnAmbosServicios() throws IOException, InterruptedException {
    doReturn(Mono.just(false)).when(redisTemplate).hasKey(anyString());
    doReturn(Mono.just(new RateLimiter.Response(false, Map.of("X-RateLimit-Remaining", "0"))))
        .when(redisRateLimiter)
        .isAllowed(anyString(), anyString());

    assertThat(get("/api/v1/users/test").statusCode()).isEqualTo(429);
    assertThat(get("/api/v1/servers/1").statusCode()).isEqualTo(429);
  }

  @Test
  void cuotaAgotadaDevuelve429EnElServicioDeVoz() throws IOException, InterruptedException {
    doReturn(Mono.just(false)).when(redisTemplate).hasKey(anyString());
    doReturn(Mono.just(new RateLimiter.Response(false, Map.of("X-RateLimit-Remaining", "0"))))
        .when(redisRateLimiter)
        .isAllowed(anyString(), anyString());

    assertThat(get("/api/v1/voice/servers/1/participants").statusCode()).isEqualTo(429);
    assertThat(send("POST", "/api/v1/voice/servers/1/channels/2/token").statusCode())
        .isEqualTo(429);
  }

  @Test
  void redisCaidoDevuelve500SinEnviarAlServicio() throws IOException, InterruptedException {
    doReturn(Mono.just(false)).when(redisTemplate).hasKey(anyString());
    doReturn(Mono.just(new RateLimiter.Response(true, Map.of("X-RateLimit-Remaining", "-1"))))
        .when(redisRateLimiter)
        .isAllowed(anyString(), anyString());

    var response = get("/api/v1/users/test");
    assertThat(response.statusCode()).isEqualTo(500);
    assertThat(response.body()).isEqualTo("{\"error\":\"rate_limit_unavailable\"}");
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return send("GET", path);
  }

  private HttpResponse<String> send(String method, String path)
      throws IOException, InterruptedException {
    Instant now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .issuer("https://gateway.discordia.local")
            .subject("test")
            .issuedAt(now)
            .expiresAt(now.plusSeconds(60))
            .claim("sid", "123e4567-e89b-12d3-a456-426614174001")
            .claim("username", "test")
            .build();
    String token =
        new NimbusJwtEncoder(
                new ImmutableSecret<>(
                    new SecretKeySpec(
                        TestJwtKeys.JWT_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")))
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token)
            .method(method, HttpRequest.BodyPublishers.noBody())
            .build();
    return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
  }
}
