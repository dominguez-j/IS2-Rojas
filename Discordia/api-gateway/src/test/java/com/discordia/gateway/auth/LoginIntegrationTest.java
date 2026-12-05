package com.discordia.gateway.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.gateway.TestJwtKeys;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.data.redis.core.ReactiveSetOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import reactor.core.publisher.Mono;

@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "server.shutdown=immediate"
    })
class LoginIntegrationTest {

  private static final String PIN_BODY =
      "{\"deviceId\":\"device-1234\",\"deviceSecret\":\"secret\",\"pin\":\"482915\"}";

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    TestJwtKeys.register(registry);
  }

  @LocalServerPort private int port;

  @MockitoBean private IdentityClient identityClient;

  @MockitoBean private com.discordia.gateway.ratelimit.FailClosedRedisRateLimiter rateLimiter;

  @MockitoBean private ReactiveStringRedisTemplate redisTemplate;

  @Autowired private ReactiveJwtDecoder decoder;

  private final HttpClient client = HttpClient.newHttpClient();

  @Test
  void loginEmiteJwtConUsernameComoIdentidad() throws IOException, InterruptedException {
    allowRateLimit();
    allowRefreshTokenStore();
    when(identityClient.verify("Mateo@Example.com", "password"))
        .thenReturn(Mono.just(password("Mateo")));

    var response = post("{\"identifier\":\"Mateo@Example.com\",\"password\":\"password\"}");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL)).hasValue("no-store");
    String token = response.body().split("\"accessToken\":\"")[1].split("\"")[0];
    var jwt = decoder.decode(token).block();
    assertThat(jwt.getSubject()).isEqualTo("mateo");
    assertThat(jwt.getClaimAsString("username")).isEqualTo("mateo");
    assertThat(jwt.getClaimAsStringList("roles")).containsExactly("USER");
    assertThat(jwt.getClaimAsString("sid")).isNotBlank();
    assertThat(jwt.getIssuer().toString()).isEqualTo("https://gateway.discordia.local");
    assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()))
        .isEqualTo(Duration.ofMinutes(15));
  }

  @Test
  void credencialesInvalidasDevuelven400() throws IOException, InterruptedException {
    allowRateLimit();
    when(identityClient.verify("bad", "password"))
        .thenReturn(Mono.error(new InvalidCredentialsException()));

    var response = post("{\"identifier\":\"bad\",\"password\":\"password\"}");

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("invalid_credentials");
  }

  @Test
  void servicioDeIdentidadCaidoDevuelve502() throws IOException, InterruptedException {
    allowRateLimit();
    when(identityClient.verify("test", "password"))
        .thenReturn(Mono.error(new IdentityServiceUnavailableException(null)));

    var response = post("{\"identifier\":\"test\",\"password\":\"password\"}");

    assertThat(response.statusCode()).isEqualTo(502);
    assertThat(response.body()).contains("identity_service_unavailable");
  }

  @Test
  void bodyInvalidoDevuelve400() throws IOException, InterruptedException {
    allowRateLimit();
    assertThat(post("{\"identifier\":\"test\",\"password\":\"\"}").statusCode()).isEqualTo(400);
    assertThat(post("{bad json").statusCode()).isEqualTo(400);
  }

  @Test
  void loginSinCupoDevuelve429() throws IOException, InterruptedException {
    when(rateLimiter.isAllowed(eq("auth-login"), anyString()))
        .thenReturn(Mono.just(new RateLimiter.Response(false, Map.of())));

    var response = post("{\"identifier\":\"test\",\"password\":\"password\"}");

    assertThat(response.statusCode()).isEqualTo(429);
  }

  @Test
  void redisCaidoEnLoginDevuelve500() throws IOException, InterruptedException {
    when(rateLimiter.isAllowed(eq("auth-login"), anyString()))
        .thenReturn(
            Mono.error(
                new com.discordia.gateway.ratelimit.RateLimitUnavailableException(
                    "rate_limit_unavailable")));

    var response = post("{\"identifier\":\"test\",\"password\":\"password\"}");

    assertThat(response.statusCode()).isEqualTo(500);
    assertThat(response.body()).contains("rate_limit_unavailable");
  }

  @Test
  void requestSinBearerDevuelve401() throws IOException, InterruptedException {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/users/test"))
            .GET()
            .build();
    assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode())
        .isEqualTo(401);
  }

  @Test
  void googleLoginEmiteJwtConUsernameComoIdentidad() throws IOException, InterruptedException {
    allowRateLimit();
    allowRefreshTokenStore();
    when(identityClient.verifyFederated("google", "id-token"))
        .thenReturn(Mono.just(new VerifiedUser("Mateo")));

    var response = postTo("/api/v1/auth/google", "{\"idToken\":\"id-token\"}");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL)).hasValue("no-store");
    String token = response.body().split("\"accessToken\":\"")[1].split("\"")[0];
    var jwt = decoder.decode(token).block();
    assertThat(jwt.getSubject()).isEqualTo("mateo");
    assertThat(jwt.getClaimAsString("username")).isEqualTo("mateo");
    assertThat(jwt.getClaimAsString("sid")).isNotBlank();
  }

  @Test
  void googleIdentidadInvalidaDevuelve401() throws IOException, InterruptedException {
    allowRateLimit();
    when(identityClient.verifyFederated("google", "id-token"))
        .thenReturn(Mono.error(new InvalidFederatedIdentityException()));

    var response = postTo("/api/v1/auth/google", "{\"idToken\":\"id-token\"}");

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.body()).contains("invalid_federated_identity");
  }

  @Test
  void googleProveedorCaidoDevuelve502() throws IOException, InterruptedException {
    allowRateLimit();
    when(identityClient.verifyFederated("google", "id-token"))
        .thenReturn(Mono.error(new FederatedProviderUnavailableException(null)));

    var response = postTo("/api/v1/auth/google", "{\"idToken\":\"id-token\"}");

    assertThat(response.statusCode()).isEqualTo(502);
    assertThat(response.body()).contains("federated_provider_unavailable");
  }

  @Test
  void googleBodyInvalidoDevuelve400() throws IOException, InterruptedException {
    allowRateLimit();
    assertThat(postTo("/api/v1/auth/google", "{\"idToken\":\"\"}").statusCode()).isEqualTo(400);
    assertThat(postTo("/api/v1/auth/google", "{}").statusCode()).isEqualTo(400);
  }

  @Test
  void pinLoginEmiteSesionConUsernameComoIdentidad() throws IOException, InterruptedException {
    allowRateLimit();
    allowRefreshTokenStore();
    when(identityClient.verifyPin("device-1234", "secret", "482915"))
        .thenReturn(Mono.just(new VerifiedUser("Mateo")));

    var response = postTo("/api/v1/auth/pin", PIN_BODY);

    assertThat(response.statusCode()).isEqualTo(200);
    String token = response.body().split("\"accessToken\":\"")[1].split("\"")[0];
    assertThat(decoder.decode(token).block().getSubject()).isEqualTo("mateo");
  }

  @Test
  void pinIncorrectoDevuelve400() throws IOException, InterruptedException {
    allowRateLimit();
    when(identityClient.verifyPin("device-1234", "secret", "482915"))
        .thenReturn(Mono.error(new InvalidCredentialsException()));

    var response = postTo("/api/v1/auth/pin", PIN_BODY);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.body()).contains("invalid_credentials");
  }

  @Test
  void pinBloqueadoDevuelve423ConRetryAfter() throws IOException, InterruptedException {
    allowRateLimit();
    when(identityClient.verifyPin("device-1234", "secret", "482915"))
        .thenReturn(Mono.error(new PinLockedException("300")));

    var response = postTo("/api/v1/auth/pin", PIN_BODY);

    assertThat(response.statusCode()).isEqualTo(423);
    assertThat(response.headers().firstValue(HttpHeaders.RETRY_AFTER)).hasValue("300");
    assertThat(response.body()).contains("pin_locked");
  }

  @Test
  void pinBodyInvalidoDevuelve400() throws IOException, InterruptedException {
    allowRateLimit();
    assertThat(postTo("/api/v1/auth/pin", "{\"deviceId\":\"device-1234\"}").statusCode())
        .isEqualTo(400);
  }

  @Test
  void logoutInvalidaSoloElAccessTokenDeEsaSesion() throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();
    when(identityClient.verify("test@example.com", "password"))
        .thenReturn(Mono.just(password("test")));

    String firstLogin =
        post("{\"identifier\":\"test@example.com\",\"password\":\"password\"}").body();
    String secondLogin =
        post("{\"identifier\":\"test@example.com\",\"password\":\"password\"}").body();
    String firstAccess = jsonValue(firstLogin, "accessToken");
    String firstRefresh = jsonValue(firstLogin, "refreshToken");
    String secondAccess = jsonValue(secondLogin, "accessToken");

    var logout = post("/api/v1/auth/logout", "{\"refreshToken\":\"" + firstRefresh + "\"}");

    assertThat(logout.statusCode()).isEqualTo(204);
    assertThat(getProtected(firstAccess).statusCode()).isEqualTo(401);
    assertThat(getProtected(secondAccess).statusCode()).isEqualTo(404);
  }

  @Test
  void loginWebDevuelveRefreshEnCookieHttpOnlyYNoEnElBody()
      throws IOException, InterruptedException {
    allowRateLimit();
    allowRefreshTokenStore();
    when(identityClient.verify("test@example.com", "password"))
        .thenReturn(Mono.just(password("test")));

    var response =
        webPost(
            "/api/v1/auth/login",
            "{\"identifier\":\"test@example.com\",\"password\":\"password\"}");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("accessToken").doesNotContain("refreshToken");
    assertThat(setCookie(response))
        .startsWith("__session=")
        .contains("Path=/api/v1/auth", "Max-Age=2592000", "HttpOnly", "Secure", "SameSite=Strict");
  }

  @Test
  void webYBackofficeMantienenCookiesIndependientes() throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();
    when(identityClient.verify("user@example.com", "password"))
        .thenReturn(Mono.just(new PasswordVerification("user", PlatformRole.USER, false)));
    when(identityClient.verify("staff@example.com", "password"))
        .thenReturn(Mono.just(new PasswordVerification("staff", PlatformRole.STAFF, false)));

    var webLogin =
        clientPost(
            "web",
            "/api/v1/auth/login",
            "{\"identifier\":\"user@example.com\",\"password\":\"password\"}",
            null);
    var backofficeLogin =
        clientPost(
            "backoffice",
            "/api/v1/auth/login",
            "{\"identifier\":\"staff@example.com\",\"password\":\"password\"}",
            null);
    String webCookie = cookiePair(webLogin);
    String backofficeCookie = cookiePair(backofficeLogin);
    String browserCookies = webCookie + "; " + backofficeCookie;

    assertThat(webCookie).startsWith("__session=");
    assertThat(backofficeCookie).startsWith("__backoffice_session=");
    assertThat(clientPost("backoffice", "/api/v1/auth/refresh", null, webCookie).statusCode())
        .isEqualTo(401);

    var webRefresh = clientPost("web", "/api/v1/auth/refresh", null, browserCookies);
    var backofficeRefresh = clientPost("backoffice", "/api/v1/auth/refresh", null, browserCookies);

    assertThat(
            decoder
                .decode(jsonValue(webRefresh.body(), "accessToken"))
                .block()
                .getClaimAsStringList("roles"))
        .containsExactly("USER");
    assertThat(
            decoder
                .decode(jsonValue(backofficeRefresh.body(), "accessToken"))
                .block()
                .getClaimAsStringList("roles"))
        .containsExactly("STAFF");
    assertThat(cookiePair(webRefresh)).startsWith("__session=");
    assertThat(cookiePair(backofficeRefresh)).startsWith("__backoffice_session=");
  }

  @Test
  void loginMobileNoUsaCookie() throws IOException, InterruptedException {
    allowRateLimit();
    allowRefreshTokenStore();
    when(identityClient.verify("test@example.com", "password"))
        .thenReturn(Mono.just(password("test")));

    var response = post("{\"identifier\":\"test@example.com\",\"password\":\"password\"}");

    assertThat(response.body()).contains("refreshToken");
    assertThat(response.headers().firstValue(HttpHeaders.SET_COOKIE)).isEmpty();
  }

  @Test
  void refreshWebRotaLaCookieYLogoutLaBorra() throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();
    when(identityClient.verify("test@example.com", "password"))
        .thenReturn(Mono.just(password("test")));

    var login =
        webPost(
            "/api/v1/auth/login",
            "{\"identifier\":\"test@example.com\",\"password\":\"password\"}");
    String firstCookie = cookiePair(login);

    var refresh = webPost("/api/v1/auth/refresh", null, firstCookie);
    String secondCookie = cookiePair(refresh);

    assertThat(refresh.statusCode()).isEqualTo(200);
    assertThat(refresh.body()).contains("accessToken").doesNotContain("refreshToken");
    assertThat(secondCookie).isNotEqualTo(firstCookie);
    assertThat(webPost("/api/v1/auth/refresh", null, firstCookie).statusCode()).isEqualTo(401);

    var logout = webPost("/api/v1/auth/logout", null, secondCookie);

    assertThat(logout.statusCode()).isEqualTo(204);
    assertThat(setCookie(logout)).startsWith("__session=;").contains("Max-Age=0");
    assertThat(webPost("/api/v1/auth/refresh", null, secondCookie).statusCode()).isEqualTo(401);
  }

  @Test
  void cookieSinHeaderWebEsIgnorada() throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();
    when(identityClient.verify("test@example.com", "password"))
        .thenReturn(Mono.just(password("test")));

    var login =
        webPost(
            "/api/v1/auth/login",
            "{\"identifier\":\"test@example.com\",\"password\":\"password\"}");
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/refresh"))
            .header(HttpHeaders.COOKIE, cookiePair(login))
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();

    assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode())
        .isEqualTo(401);
  }

  private HttpResponse<String> webPost(String path, String json)
      throws IOException, InterruptedException {
    return webPost(path, json, null);
  }

  private HttpResponse<String> webPost(String path, String json, String cookie)
      throws IOException, InterruptedException {
    return clientPost("web", path, json, cookie);
  }

  private HttpResponse<String> clientPost(
      String clientName, String path, String json, String cookie)
      throws IOException, InterruptedException {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("X-Client", clientName);
    if (cookie != null) {
      builder.header(HttpHeaders.COOKIE, cookie);
    }
    if (json != null) {
      builder
          .header(HttpHeaders.CONTENT_TYPE, "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(json));
    } else {
      builder.POST(HttpRequest.BodyPublishers.noBody());
    }
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private String setCookie(HttpResponse<String> response) {
    return response.headers().firstValue(HttpHeaders.SET_COOKIE).orElseThrow();
  }

  /** "nombre=valor" tal como lo reenviaría el navegador en el header Cookie. */
  private String cookiePair(HttpResponse<String> response) {
    return setCookie(response).split(";")[0];
  }

  private static final String LOGIN_BODY =
      "{\"identifier\":\"mateo@example.com\",\"password\":\"password\"}";

  @Test
  void loginConDosFactoresDevuelveUnDesafioYNoLaSesion() throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();
    requireTwoFactor();

    var response = webPost("/api/v1/auth/login", LOGIN_BODY);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue(HttpHeaders.CACHE_CONTROL)).hasValue("no-store");
    assertThat(response.headers().firstValue(HttpHeaders.SET_COOKIE)).isEmpty();
    assertThat(response.body())
        .contains("\"twoFactorRequired\":true", "\"expiresIn\":300", "challengeToken")
        .doesNotContain("accessToken", "refreshToken");
  }

  @Test
  void segundoFactorCorrectoEmiteLaSesionUnaSolaVez() throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();
    requireTwoFactor();
    when(identityClient.verifyTwoFactor("mateo", "123456"))
        .thenReturn(Mono.just(new TwoFactorVerification("mateo", PlatformRole.USER, false, 10)));
    String challenge = jsonValue(post(LOGIN_BODY).body(), "challengeToken");

    var response = post("/api/v1/auth/two-factor", twoFactorBody(challenge, "123456"));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(decoder.decode(jsonValue(response.body(), "accessToken")).block().getSubject())
        .isEqualTo("mateo");
    assertThat(response.body()).contains("\"recoveryCodeUsed\":false");
    var reused = post("/api/v1/auth/two-factor", twoFactorBody(challenge, "123456"));
    assertThat(reused.statusCode()).isEqualTo(401);
    assertThat(reused.body()).contains("two_factor_challenge_invalid");
  }

  @Test
  void codigoDeRecuperacionInformaCuantosQuedan() throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();
    requireTwoFactor();
    when(identityClient.verifyTwoFactor("mateo", "k7mq-2xpd"))
        .thenReturn(Mono.just(new TwoFactorVerification("mateo", PlatformRole.USER, true, 9)));
    String challenge = jsonValue(post(LOGIN_BODY).body(), "challengeToken");

    var response = webPost("/api/v1/auth/two-factor", twoFactorBody(challenge, "k7mq-2xpd"));

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body())
        .contains("\"recoveryCodeUsed\":true", "\"remainingRecoveryCodes\":9")
        .doesNotContain("refreshToken");
    assertThat(setCookie(response)).startsWith("__session=");
  }

  @Test
  void cincoCodigosIncorrectosInvalidanElDesafio() throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();
    requireTwoFactor();
    when(identityClient.verifyTwoFactor(eq("mateo"), anyString()))
        .thenReturn(Mono.error(new InvalidTwoFactorCodeException()));
    String challenge = jsonValue(post(LOGIN_BODY).body(), "challengeToken");

    for (int attempt = 1; attempt < 5; attempt++) {
      var response = post("/api/v1/auth/two-factor", twoFactorBody(challenge, "000000"));
      assertThat(response.statusCode()).isEqualTo(400);
      assertThat(response.body()).contains("invalid_two_factor_code");
    }
    var fifth = post("/api/v1/auth/two-factor", twoFactorBody(challenge, "000000"));
    assertThat(fifth.statusCode()).isEqualTo(401);
    assertThat(fifth.body()).contains("two_factor_attempts_exceeded");

    when(identityClient.verifyTwoFactor("mateo", "123456"))
        .thenReturn(Mono.just(new TwoFactorVerification("mateo", PlatformRole.USER, false, 10)));
    var afterLock = post("/api/v1/auth/two-factor", twoFactorBody(challenge, "123456"));
    assertThat(afterLock.statusCode()).isEqualTo(401);
    assertThat(afterLock.body()).contains("two_factor_challenge_invalid");
  }

  @Test
  void desafioInexistenteDevuelve401() throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();

    var response = post("/api/v1/auth/two-factor", twoFactorBody("unknown", "123456"));

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.body()).contains("two_factor_challenge_invalid");
  }

  @Test
  void segundoFactorBodyInvalidoDevuelve400() throws IOException, InterruptedException {
    allowRateLimit();
    assertThat(post("/api/v1/auth/two-factor", "{\"challengeToken\":\"x\"}").statusCode())
        .isEqualTo(400);
  }

  private void requireTwoFactor() {
    when(identityClient.verify("mateo@example.com", "password"))
        .thenReturn(Mono.just(new PasswordVerification("mateo", PlatformRole.USER, true)));
  }

  private static String twoFactorBody(String challenge, String code) {
    return "{\"challengeToken\":\"" + challenge + "\",\"code\":\"" + code + "\"}";
  }

  private void allowRateLimit() {
    when(rateLimiter.isAllowed(eq("auth-login"), anyString()))
        .thenReturn(Mono.just(new RateLimiter.Response(true, Map.of())));
    when(rateLimiter.isAllowed(eq("auth-session"), anyString()))
        .thenReturn(Mono.just(new RateLimiter.Response(true, Map.of())));
  }

  @Test
  void refreshFederadoConservaUsernameYSesionYNoPermiteReutilizarToken()
      throws IOException, InterruptedException {
    allowRateLimit();
    allowStatefulRefreshTokenStore();
    when(identityClient.verifyFederated("google", "id-token"))
        .thenReturn(Mono.just(new VerifiedUser("Mateo")));
    var login = post("/api/v1/auth/google", "{\"idToken\":\"id-token\"}");
    assertThat(login.statusCode()).isEqualTo(200);
    var original = decoder.decode(jsonValue(login.body(), "accessToken")).block();
    String refreshBody = "{\"refreshToken\":\"" + jsonValue(login.body(), "refreshToken") + "\"}";

    var response = post("/api/v1/auth/refresh", refreshBody);

    assertThat(response.statusCode()).isEqualTo(200);
    var refreshed = decoder.decode(jsonValue(response.body(), "accessToken")).block();
    assertThat(refreshed.getSubject()).isEqualTo("mateo");
    assertThat(refreshed.getClaimAsString("sid")).isEqualTo(original.getClaimAsString("sid"));
    assertThat(refreshed.getId()).isNotEqualTo(original.getId());
    assertThat(post("/api/v1/auth/refresh", refreshBody).statusCode()).isEqualTo(401);
    assertThat(
            post(
                    "/api/v1/auth/logout",
                    "{\"refreshToken\":\"" + jsonValue(response.body(), "refreshToken") + "\"}")
                .statusCode())
        .isEqualTo(204);
    assertThat(getProtected(jsonValue(login.body(), "accessToken")).statusCode()).isEqualTo(401);
    assertThat(getProtected(jsonValue(response.body(), "accessToken")).statusCode()).isEqualTo(401);
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private void allowRefreshTokenStore() {
    ReactiveValueOperations<String, String> valueOps = mock(ReactiveValueOperations.class);
    ReactiveSetOperations<String, String> setOps = mock(ReactiveSetOperations.class);
    when(redisTemplate.opsForValue()).thenReturn(valueOps);
    when(redisTemplate.opsForSet()).thenReturn(setOps);
    when(valueOps.set(anyString(), anyString(), any(Duration.class))).thenReturn(Mono.just(true));
    when(setOps.add(anyString(), anyString())).thenReturn(Mono.just(1L));
    when(redisTemplate.expire(anyString(), any(Duration.class))).thenReturn(Mono.just(true));
    when(redisTemplate.hasKey(anyString())).thenReturn(Mono.just(false));
  }

  private static PasswordVerification password(String username) {
    return new PasswordVerification(username, PlatformRole.USER, false);
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private void allowStatefulRefreshTokenStore() {
    Map<String, String> values = new ConcurrentHashMap<>();
    ReactiveValueOperations<String, String> valueOps = mock(ReactiveValueOperations.class);
    ReactiveSetOperations<String, String> setOps = mock(ReactiveSetOperations.class);
    when(redisTemplate.opsForValue()).thenReturn(valueOps);
    when(redisTemplate.opsForSet()).thenReturn(setOps);
    when(valueOps.set(anyString(), anyString(), any(Duration.class)))
        .thenAnswer(
            invocation -> {
              values.put(invocation.getArgument(0), invocation.getArgument(1));
              return Mono.just(true);
            });
    when(valueOps.getAndDelete(anyString()))
        .thenAnswer(invocation -> Mono.justOrEmpty(values.remove(invocation.getArgument(0))));
    when(valueOps.get(anyString()))
        .thenAnswer(invocation -> Mono.justOrEmpty(values.get(invocation.getArgument(0))));
    when(valueOps.increment(anyString()))
        .thenAnswer(
            invocation ->
                Mono.just(
                    Long.parseLong(
                        values.merge(
                            invocation.getArgument(0),
                            "1",
                            (current, one) -> String.valueOf(Long.parseLong(current) + 1)))));
    when(redisTemplate.delete(any(String[].class)))
        .thenAnswer(
            invocation -> {
              long deleted = 0;
              for (Object key : invocation.getRawArguments()) {
                if (key instanceof String[] keys) {
                  for (String k : keys) deleted += values.remove(k) != null ? 1 : 0;
                } else if (values.remove((String) key) != null) {
                  deleted++;
                }
              }
              return Mono.just(deleted);
            });
    when(setOps.add(anyString(), anyString())).thenReturn(Mono.just(1L));
    when(setOps.remove(anyString(), anyString())).thenReturn(Mono.just(1L));
    when(redisTemplate.expire(anyString(), any(Duration.class))).thenReturn(Mono.just(true));
    when(redisTemplate.hasKey(anyString()))
        .thenAnswer(invocation -> Mono.just(values.containsKey(invocation.getArgument(0))));
  }

  private HttpResponse<String> post(String json) throws IOException, InterruptedException {
    return post("/api/v1/auth/login", json);
  }

  private HttpResponse<String> post(String path, String json)
      throws IOException, InterruptedException {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header(HttpHeaders.CONTENT_TYPE, "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> postTo(String path, String json)
      throws IOException, InterruptedException {
    return post(path, json);
  }

  private HttpResponse<String> getProtected(String accessToken)
      throws IOException, InterruptedException {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/does-not-exist"))
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
            .GET()
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private String jsonValue(String json, String field) {
    return json.split("\\\"" + field + "\\\":\\\"")[1].split("\\\"")[0];
  }
}
