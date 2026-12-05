package com.discordia.gateway.auth.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.gateway.TestJwtKeys;
import com.discordia.gateway.auth.IdentityClient;
import com.discordia.gateway.auth.PasswordVerification;
import com.discordia.gateway.auth.PlatformRole;
import com.discordia.gateway.auth.SessionRevocationListener;
import com.discordia.gateway.auth.SessionRevocationPublisher;
import com.discordia.gateway.auth.SessionRevocationService;
import com.discordia.gateway.auth.TwoFactorVerification;
import com.discordia.gateway.auth.VerifiedUser;
import com.discordia.gateway.ratelimit.FailClosedRedisRateLimiter;
import com.discordia.gateway.ratelimit.RateLimitUnavailableException;
import com.discordia.gateway.security.JwtConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@EnabledIfEnvironmentVariable(named = "GW_TEST_POSTGRES_JDBC_URL", matches = ".+")
@EnabledIfEnvironmentVariable(named = "GW_TEST_REDIS_URL", matches = ".+")
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "ACCOUNT_SWITCHER_ENABLED=true", "spring.rabbitmq.listener.simple.auto-startup=false",
      "server.shutdown=immediate", "CORS_ALLOWED_ORIGINS=https://frontend.example",
      "DEVICE_ACCOUNTS_MAINTENANCE_CRON=-"
    })
class DeviceAccountsHttpTest {

  private static final String ROOT = "/api/v1/auth/device";
  private static final String NATIVE_HEADER = "X-Discordia-Device-Session";
  private static final String SCHEMA =
      "gw_device_http_" + UUID.randomUUID().toString().replace("-", "");
  private static final HttpClient CLIENT = HttpClient.newHttpClient();
  private static final Duration TIMEOUT = Duration.ofSeconds(10);
  private static final ObjectMapper JSON = new ObjectMapper();

  @LocalServerPort private int port;
  @MockitoBean private IdentityClient identity;
  @MockitoBean private FailClosedRedisRateLimiter rateLimiter;
  @Autowired private ReactiveJwtDecoder decoder;
  @Autowired private ReactiveStringRedisTemplate redis;
  @Autowired private SessionRevocationListener revocations;
  @Autowired private SessionRevocationService legacyRevocations;
  @Autowired private DeviceAccountRemovalService removals;
  @Autowired private DeviceRevocationConfirmationListener confirmations;
  @Autowired private RabbitListenerEndpointRegistry rabbitListeners;
  @Autowired private RabbitTemplate rabbit;
  @Autowired private DeviceCredentialService deviceCredentials;
  @MockitoSpyBean private DeviceAccountsRepository deviceAccounts;
  @MockitoBean private SessionRevocationPublisher publication;
  @MockitoSpyBean private LinkedDeviceSessions linkedSessions;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) throws SQLException {
    execute("CREATE SCHEMA " + SCHEMA);
    TestJwtKeys.register(registry);
    registry.add(
        "DEVICE_ACCOUNTS_JDBC_URL", () -> withSchema("GW_TEST_POSTGRES_JDBC_URL", "currentSchema"));
    registry.add(
        "DEVICE_ACCOUNTS_R2DBC_URL", () -> withSchema("GW_TEST_POSTGRES_R2DBC_URL", "schema"));
    registry.add("DEVICE_ACCOUNTS_DB_USERNAME", () -> System.getenv("GW_TEST_POSTGRES_USERNAME"));
    registry.add(
        "DEVICE_ACCOUNTS_DB_PASSWORD",
        () -> System.getenv().getOrDefault("GW_TEST_POSTGRES_PASSWORD", ""));
    registry.add("spring.data.redis.url", () -> System.getenv("GW_TEST_REDIS_URL"));
    if (System.getenv("GW_TEST_NS_URL") != null) {
      registry.add("NOTIFICATIONS_SERVICE_URI", () -> System.getenv("GW_TEST_NS_URL"));
      registry.add("spring.rabbitmq.addresses", () -> System.getenv("NS_TEST_LAVINMQ_URL"));
    }
  }

  @AfterAll
  static void close() throws SQLException {
    CLIENT.close();
    execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
  }

  @BeforeEach
  void allowRequests() {
    when(rateLimiter.isAllowed(anyString(), anyString()))
        .thenReturn(Mono.just(new RateLimiter.Response(true, Map.of())));
    when(identity.verify(anyString(), anyString()))
        .thenAnswer(
            invocation ->
                Mono.just(
                    new PasswordVerification(invocation.getArgument(0), PlatformRole.USER, false)));
    when(publication.publishRecorded(any(), any(), any())).thenReturn(Mono.empty());
  }

  @Test
  void disabledSelectorKeepsValidatingPreviouslyIssuedLinkedTokensWithoutPostgres()
      throws Exception {
    var headers = newNative();
    var linked = login("rollback-f4", "", headers);
    try (var rollback = new AnnotationConfigApplicationContext()) {
      var beans = rollback.getBeanFactory();
      beans.setConversionService(ApplicationConversionService.getSharedInstance());
      beans.registerSingleton("redisTemplate", redis);
      beans.registerSingleton("legacyRevocations", legacyRevocations);
      TestPropertyValues.of(
              "ACCOUNT_SWITCHER_ENABLED=false", "DISCORDIA_JWT_SECRET=" + TestJwtKeys.JWT_SECRET)
          .applyTo(rollback);
      rollback.register(
          JwtConfiguration.class, LinkedDeviceSessions.class, DeviceAccountsConfiguration.class);
      rollback.refresh();
      assertThat(rollback.getBeansOfType(DeviceAccountsRepository.class)).isEmpty();
      var rollbackDecoder = rollback.getBean(ReactiveJwtDecoder.class);
      assertThat(rollbackDecoder.decode(token(linked)).block(TIMEOUT).getSubject())
          .isEqualTo("rollback-f4");
      assertThat(send("DELETE", "/accounts/rollback-f4", null, headers).statusCode())
          .isEqualTo(204);
      assertThat(rollbackDecoder.decode(token(linked)).materialize().block(TIMEOUT).isOnError())
          .isTrue();
    }
  }

  @Test
  void webKeepsTheTwoSessionsIndependentAndIssuesOnlyTheRequestedJwt() throws Exception {
    var created = send("POST", "", null, "X-Client", "web", "Origin", "https://frontend.example");
    assertThat(created.statusCode()).isEqualTo(200);
    String cookie = created.headers().firstValue("Set-Cookie").orElseThrow();
    assertThat(cookie)
        .startsWith("__discordia_device=")
        .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/v1/auth/device");
    assertThat(body(created).has("deviceCredential")).isFalse();
    String[] web = {
      "X-Client",
      "web",
      "Cookie",
      cookie.split(";", 2)[0] + "; __session=legacy; __backoffice_session=admin"
    };

    var ana = login("ana-f2", "", web);
    var ben = login("ben-f2", "", web);
    assertThat(ana.statusCode()).isEqualTo(200);
    assertThat(ben.statusCode()).isEqualTo(200);
    assertThat(body(ana).has("refreshToken")).isFalse();
    String anaToken = body(ana).get("accessToken").asText();
    var anaClaims = decoder.decode(anaToken).block(TIMEOUT);
    assertThat(anaClaims.getSubject()).isEqualTo("ana-f2");
    assertThat(anaClaims.getClaimAsString("session_mode")).isEqualTo("linked_device");
    var installation =
        UUID.fromString(anaClaims.getClaimAsString(LinkedDeviceSessions.INSTALLATION_CLAIM));
    var benClaims = decoder.decode(body(ben).get("accessToken").asText()).block(TIMEOUT);
    assertThat(benClaims.getClaimAsString(LinkedDeviceSessions.INSTALLATION_CLAIM))
        .isEqualTo(installation.toString());
    String anaKey =
        LinkedDeviceSessions.sessionKey(
            "ana-f2", UUID.fromString(anaClaims.getClaimAsString("sid")));
    assertThat(redis.expire(anaKey, Duration.ofMinutes(5)).block(TIMEOUT)).isTrue();

    var listed = send("GET", "/accounts", null, web);
    assertThat(listed.headers().firstValue("Cache-Control")).hasValue("no-store");
    assertThat(listed.body())
        .contains("ana-f2", "ben-f2", "ready")
        .doesNotContain(anaToken, "refreshToken");
    var changed = send("POST", "/accounts/ben-f2/refresh", null, web);
    assertThat(changed.statusCode()).isEqualTo(200);
    assertThat(body(changed).get("username").asText()).isEqualTo("ben-f2");
    assertThat(
            decoder
                .decode(body(changed).get("accessToken").asText())
                .block(TIMEOUT)
                .getClaimAsString(LinkedDeviceSessions.INSTALLATION_CLAIM))
        .isEqualTo(installation.toString());
    assertThat(decoder.decode(anaToken).block(TIMEOUT).getSubject()).isEqualTo("ana-f2");
    assertThat(redis.getExpire(anaKey).block(TIMEOUT)).isLessThanOrEqualTo(Duration.ofMinutes(5));
  }

  @Test
  void nativeCreationReturnsCredentialOnceAndAnotherInstallationCannotUseItToSelectAnAccount()
      throws Exception {
    String[] first = newNative();
    String[] second = newNative();
    assertThat(login("private-f2", "", first).statusCode()).isEqualTo(200);
    var reused = send("POST", "", null, first);
    assertThat(reused.statusCode()).isEqualTo(200);
    assertThat(body(reused).has("deviceCredential")).isFalse();
    assertError(
        send("POST", "/accounts/private-f2/refresh", null, second), 404, "account_not_linked");
    assertError(
        login("private-f2", "?expectedUsername=private-f2", second), 404, "account_not_linked");
    assertError(
        login("private-f2", "?expectedUsername=someone-f2", first),
        403,
        "account_identity_mismatch");
  }

  @Test
  void linkedSessionRevocationLeavesTheDurableListIntactAndRejectsPreviouslyIssuedJwt()
      throws Exception {
    String[] nativeHeaders = newNative();
    var first = login("revoked-f2", "", nativeHeaders);
    String token = body(first).get("accessToken").asText();
    var before = decoder.decode(token).block(TIMEOUT);

    revocations.onSessionsRevoked(
        "{\"event_id\":\"test\",\"username\":\"revoked-f2\",\"occurred_at\":\"now\"}");
    assertError(
        send("POST", "/accounts/revoked-f2/refresh", null, nativeHeaders), 401, "reauth_required");
    assertThat(send("GET", "/accounts", null, nativeHeaders).body())
        .contains("revoked-f2", "reauth_required");
    assertThat(decoder.decode(token).materialize().block(TIMEOUT).isOnError()).isTrue();

    var renewed = login("revoked-f2", "?expectedUsername=revoked-f2", nativeHeaders);
    var after = decoder.decode(body(renewed).get("accessToken").asText()).block(TIMEOUT);
    assertThat(after.getClaimAsString("sid")).isNotEqualTo(before.getClaimAsString("sid"));
  }

  @Test
  void replacesThePreviousSidAndDistinguishesUnavailableRedisFromAnAbsentSession()
      throws Exception {
    String[] headers = newNative();
    String username = "replace-f2";
    var first = login(username, "", headers);
    String firstToken = body(first).path("accessToken").asText();
    assertThat(decoder.decode(firstToken).block(TIMEOUT).getSubject()).isEqualTo(username);
    var replacement = login(username, "?expectedUsername=" + username, headers);
    assertThat(replacement.statusCode()).isEqualTo(200);
    assertThat(decoder.decode(firstToken).materialize().block(TIMEOUT).isOnError()).isTrue();
    var jwt = decoder.decode(body(replacement).path("accessToken").asText()).block(TIMEOUT);
    String redisKey =
        LinkedDeviceSessions.sessionKey(username, UUID.fromString(jwt.getClaimAsString("sid")));
    redis.delete(redisKey).block(TIMEOUT);
    redis.opsForList().rightPush(redisKey, "wrong-type-fixture").block(TIMEOUT);
    try {
      assertError(send("GET", "/accounts", null, headers), 503, "device_auth_unavailable");
      assertError(
          send("POST", "/accounts/" + username + "/refresh", null, headers),
          503,
          "device_auth_unavailable");
    } finally {
      redis.delete(redisKey).block(TIMEOUT);
    }
    assertError(
        send("POST", "/accounts/" + username + "/refresh", null, headers), 401, "reauth_required");
    assertThat(send("GET", "/accounts", null, headers).body())
        .contains(username, "reauth_required");
  }

  @Test
  void rejectsInvalidInstallationCredentialsAndHonorsTheExistingAuthBuckets() throws Exception {
    assertError(
        send("POST", "", null, "X-Client", "web", "Cookie", "__discordia_device=expired"),
        401,
        "device_session_required");
    assertError(
        send("GET", "/accounts", null, "X-Client", "web", NATIVE_HEADER, "wrong-channel"),
        400,
        "invalid_device_transport");
    assertError(
        send(
            "GET",
            "/accounts",
            null,
            "X-Client",
            "native",
            "Cookie",
            "__discordia_device=wrong-channel"),
        400,
        "invalid_device_transport");
    String[] headers = newNative();
    assertError(
        login("bad-name-f2", "?expectedUsername=BAD", headers), 400, "invalid_account_username");

    when(rateLimiter.isAllowed(eq("auth-login"), anyString()))
        .thenReturn(Mono.just(new RateLimiter.Response(false, Map.of())));
    assertError(login("throttled-f2", "", headers), 429, "rate_limit_exceeded");
    when(rateLimiter.isAllowed(eq("auth-session"), anyString()))
        .thenReturn(Mono.error(new RateLimitUnavailableException("rate_limit_unavailable")));
    assertError(send("GET", "/accounts", null, headers), 503, "rate_limit_unavailable");
  }

  @Test
  void twoFactorChallengeBelongsToItsInstallationAndCanBeConsumedOnlyOnce() throws Exception {
    String[] first = newNative();
    String[] second = newNative();
    when(identity.verify("mfa-f2", "password"))
        .thenReturn(Mono.just(new PasswordVerification("mfa-f2", PlatformRole.USER, true)));
    when(identity.verifyTwoFactor("mfa-f2", "123456"))
        .thenReturn(Mono.just(new TwoFactorVerification("mfa-f2", PlatformRole.USER, true, 3)));
    var challenge = login("mfa-f2", "", first);
    assertThat(challenge.statusCode()).isEqualTo(200);
    assertThat(body(challenge).get("twoFactorRequired").asBoolean()).isTrue();
    assertThat(send("GET", "/accounts", null, first).body()).doesNotContain("mfa-f2");
    String continuation =
        "{\"challengeToken\":\""
            + body(challenge).get("challengeToken").asText()
            + "\",\"code\":\"123456\"}";
    assertError(
        send("POST", "/accounts/two-factor", continuation, second),
        401,
        "two_factor_challenge_invalid");
    var complete = send("POST", "/accounts/two-factor", continuation, first);
    assertThat(complete.statusCode()).isEqualTo(200);
    assertThat(body(complete).get("remainingRecoveryCodes").asInt()).isEqualTo(3);
    assertError(
        send("POST", "/accounts/two-factor", continuation, first),
        401,
        "two_factor_challenge_invalid");
  }

  @Test
  void googleAndPinShareTheSameAccountLimit() throws Exception {
    String[] headers = newNative();
    for (int index = 0; index < 5; index++) {
      assertThat(login("limit-f2-" + index, "", headers).statusCode()).isEqualTo(200);
    }
    when(identity.verifyFederated("google", "proof"))
        .thenReturn(Mono.just(new VerifiedUser("sixth-f2")));
    var rejected = send("POST", "/accounts/google", "{\"idToken\":\"proof\"}", headers);
    assertError(rejected, 409, "account_limit_reached");
    assertThat(body(rejected).get("accountLimit").asInt()).isEqualTo(5);
    when(identity.verifyPin("device-1234", "secret", "482915"))
        .thenReturn(Mono.just(new VerifiedUser("limit-f2-0")));
    assertThat(
            send(
                    "POST",
                    "/accounts/pin?expectedUsername=limit-f2-0",
                    "{\"deviceId\":\"device-1234\",\"deviceSecret\":\"secret\",\"pin\":\"482915\"}",
                    headers)
                .statusCode())
        .isEqualTo(200);
  }

  @Test
  void rejectsUnsupportedClientsAndCrossOriginCookieRequests() throws Exception {
    assertError(
        send("GET", "/accounts", null, "X-Client", "backoffice"), 400, "invalid_device_transport");
    assertError(send("GET", "/accounts", null, "X-Client", "web"), 401, "device_session_required");
    assertThat(
            send(
                    "OPTIONS",
                    "/accounts",
                    null,
                    "Origin",
                    "https://attacker.example",
                    "Access-Control-Request-Method",
                    "GET",
                    "Access-Control-Request-Headers",
                    "X-Client")
                .statusCode())
        .isEqualTo(403);
    var preflight =
        send(
            "OPTIONS",
            "/accounts",
            null,
            "Origin",
            "https://frontend.example",
            "Access-Control-Request-Method",
            "GET",
            "Access-Control-Request-Headers",
            "X-Client");
    assertThat(preflight.statusCode()).isEqualTo(200);
    assertThat(preflight.headers().firstValue("Access-Control-Allow-Credentials")).hasValue("true");
    assertError(
        send("POST", "", null, "X-Client", "native", "Origin", "https://frontend.example"),
        400,
        "invalid_device_transport");
  }

  @Test
  void removalRevokesOnlyTheSelectedInstallationAndReAddDoesNotInheritTheOldSid() throws Exception {
    var first = newNative();
    var second = newNative();
    var removed = login("remove-f3", "", first);
    var other = login("remove-f3", "", second);
    var neighbor = login("neighbor-f3", "", first);
    UUID oldSid = sid(removed);

    var response = send("DELETE", "/accounts/remove-f3", null, first);
    assertThat(response.statusCode()).isEqualTo(204);
    assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-store");
    assertThat(send("DELETE", "/accounts/remove-f3", null, first).statusCode()).isEqualTo(204);
    assertError(
        send("POST", "/accounts/remove-f3/refresh", null, first), 404, "account_not_linked");
    assertError(
        login("remove-f3", "?expectedUsername=remove-f3", first), 404, "account_not_linked");
    assertThat(send("GET", "/accounts", null, first).body())
        .contains("neighbor-f3")
        .doesNotContain("remove-f3");
    clearInvocations(deviceAccounts);
    assertThat(decoder.decode(token(removed)).materialize().block(TIMEOUT).isOnError()).isTrue();
    assertThat(decoder.decode(token(other)).block(TIMEOUT).getSubject()).isEqualTo("remove-f3");
    assertThat(decoder.decode(token(neighbor)).block(TIMEOUT).getSubject())
        .isEqualTo("neighbor-f3");
    verifyNoInteractions(deviceAccounts);
    assertThat(sid(login("remove-f3", "", first))).isNotEqualTo(oldSid);
  }

  @Test
  void partialRemovalSurvivesRedisFailureAndTheWorkerRecoversWithoutAClientRetry()
      throws Exception {
    var headers = newNative();
    String username = "retry-f3";
    var access = login(username, "", headers);
    UUID sid = sid(access);
    doReturn(Mono.error(new DataAccessResourceFailureException("Redis fixture")))
        .doReturn(Mono.error(new DataAccessResourceFailureException("Redis fixture")))
        .doCallRealMethod()
        .when(linkedSessions)
        .revoke(username, sid);

    assertError(
        send("DELETE", "/accounts/" + username, null, headers), 503, "device_auth_unavailable");
    assertThat(send("GET", "/accounts", null, headers).body()).contains(username, "removing");
    assertError(
        send("POST", "/accounts/" + username + "/refresh", null, headers), 409, "account_removing");
    assertError(login(username, "", headers), 409, "account_removing");

    removals.runBatch().block(TIMEOUT);
    assertThat(send("GET", "/accounts", null, headers).body()).contains(username, "removing");
    removals.runBatch().block(TIMEOUT);
    verify(publication).publishRecorded(any(), eq(sid), any());
    assertThat(send("DELETE", "/accounts/" + username, null, headers).statusCode()).isEqualTo(204);
    assertThat(decoder.decode(token(access)).materialize().block(TIMEOUT).isOnError()).isTrue();
  }

  @Test
  void retryFinishesTheRemovalWhenPostgresFailsAfterRevokingRedis() throws Exception {
    var headers = newNative();
    String username = "sql-f3";
    var access = login(username, "", headers);
    UUID sid = sid(access);
    doReturn(Mono.error(new TimeoutException("Postgres fixture")))
        .doCallRealMethod()
        .when(deviceAccounts)
        .completeRemoval(
            argThat(removal -> removal != null && sid.equals(removal.sid())), any(Duration.class));

    assertError(
        send("DELETE", "/accounts/" + username, null, headers), 503, "device_auth_unavailable");
    assertThat(decoder.decode(token(access)).materialize().block(TIMEOUT).isOnError()).isTrue();
    assertThat(send("GET", "/accounts", null, headers).body()).contains(username, "removing");
    assertThat(countRows("device_revocation_outbox", "session_id", sid)).isZero();
    when(publication.publishRecorded(any(), eq(sid), any()))
        .thenReturn(Mono.error(new IllegalStateException("Broker fixture")));
    assertThat(send("DELETE", "/accounts/" + username, null, headers).statusCode()).isEqualTo(204);
    assertThat(countRows("device_revocation_outbox", "session_id", sid)).isEqualTo(1);
  }

  @Test
  void classicLogoutStillPublishesBestEffortWithoutAnOutboxEvenWhenTheSelectorIsEnabled()
      throws Exception {
    var legacy =
        sendAbsolute(
                "POST",
                "/api/v1/auth/login",
                "{\"identifier\":\"direct-legacy\",\"password\":\"password\"}")
            .get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
    String refresh = body(legacy).path("refreshToken").asText();
    UUID sid = sid(legacy);
    when(publication.publish(sid))
        .thenReturn(Mono.error(new IllegalStateException("Broker fixture")));
    clearInvocations(deviceAccounts);

    var response =
        sendAbsolute("POST", "/api/v1/auth/logout", "{\"refreshToken\":\"" + refresh + "\"}")
            .get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

    assertThat(response.statusCode()).isEqualTo(204);
    assertThat(decoder.decode(token(legacy)).materialize().block(TIMEOUT).isOnError()).isTrue();
    verify(publication).publish(sid);
    verify(publication, never()).publishRecorded(any(), eq(sid), any());
    verifyNoInteractions(deviceAccounts);
    assertThat(countRows("device_revocation_outbox", "session_id", sid)).isZero();
  }

  @Test
  void aSingleSweepDrainsMoreThanOneBatchOfDueOutboxEvents() throws Exception {
    var headers = newNative();
    UUID installation = deviceCredentials.resolve(headers[3]).block(TIMEOUT).id();
    execute(
        "INSERT INTO "
            + SCHEMA
            + ".device_revocation_outbox "
            + "(event_id, installation_id, session_id, occurred_at, next_attempt_at) "
            + "SELECT gen_random_uuid(), '"
            + installation
            + "', gen_random_uuid(), NOW(), NOW() "
            + "FROM generate_series(1, 22)");

    removals.runBatch().block(TIMEOUT);

    assertThat(countRows("device_revocation_outbox", "installation_id", installation))
        .isEqualTo(22);
    verify(publication, atLeast(22)).publishRecorded(any(), any(), any());
  }

  @Test
  void deviceRemovalWaitsForItsDirectAttemptAndRetainsFailuresForTheSweep() throws Exception {
    var nativeHeaders = newNative();
    var access = login("direct-device", "", nativeHeaders);
    UUID sid = sid(access);
    var started = new CountDownLatch(1);
    var broker = Sinks.<Void>empty();
    when(publication.publishRecorded(any(), eq(sid), any()))
        .thenReturn(
            Mono.defer(
                () -> {
                  started.countDown();
                  return broker.asMono();
                }),
            Mono.empty());

    var response = sendAsync("DELETE", "/accounts/direct-device", null, nativeHeaders);
    try {
      assertThat(started.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
      assertThat(response).isNotDone();
      assertThat(countRows("device_revocation_outbox", "session_id", sid)).isEqualTo(1);
      assertThat(decoder.decode(token(access)).materialize().block(TIMEOUT).isOnError()).isTrue();
    } finally {
      broker.tryEmitError(new IllegalStateException("Broker fixture"));
    }
    assertThat(response.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS).statusCode()).isEqualTo(204);
    assertThat(countRows("device_revocation_outbox", "session_id", sid)).isEqualTo(1);
    execute(
        "UPDATE "
            + SCHEMA
            + ".device_revocation_outbox SET next_attempt_at = NOW() WHERE session_id = '"
            + sid
            + "'");
    removals.runBatch().block(TIMEOUT);
    var eventId = org.mockito.ArgumentCaptor.forClass(UUID.class);
    verify(publication, times(2)).publishRecorded(eventId.capture(), eq(sid), any());
    assertThat(eventId.getAllValues()).containsOnly(eventId.getValue());
    assertThat(countRows("device_revocation_outbox", "session_id", sid)).isEqualTo(1);
    confirmations.confirm(confirmation(eventId.getValue(), UUID.randomUUID()));
    assertThat(countRows("device_revocation_outbox", "session_id", sid)).isEqualTo(1);
    confirmations.confirm(confirmation(eventId.getValue(), sid));
    confirmations.confirm(confirmation(eventId.getValue(), sid));
    assertThat(countRows("device_revocation_outbox", "session_id", sid)).isZero();
  }

  @Test
  void jwtReturnedByAConcurrentRefreshCannotSurviveTheConfirmedRemoval() throws Exception {
    var headers = newNative();
    String username = "race-f3";
    var original = login(username, "", headers);
    UUID sid = sid(original);
    var entered = new CountDownLatch(1);
    var release = Sinks.<Void>empty();
    doAnswer(
            invocation -> {
              @SuppressWarnings("unchecked")
              var lookup =
                  (Mono<com.discordia.gateway.auth.AuthenticatedSession>)
                      invocation.callRealMethod();
              return Mono.defer(
                  () -> {
                    entered.countDown();
                    return release.asMono().then(lookup);
                  });
            })
        .when(linkedSessions)
        .lookup(username, sid, true);

    var refresh = sendAsync("POST", "/accounts/" + username + "/refresh", null, headers);
    CompletableFuture<HttpResponse<String>> deletion;
    try {
      assertThat(entered.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
      deletion = sendAsync("DELETE", "/accounts/" + username, null, headers);
    } finally {
      release.tryEmitEmpty();
    }
    assertThat(deletion.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS).statusCode()).isEqualTo(204);
    var response = refresh.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(decoder.decode(token(response)).materialize().block(TIMEOUT).isOnError()).isTrue();
  }

  @Test
  void expiredInstallationIsRevokedAndPurgedAfterTheOutboxIsConfirmed() throws Exception {
    var expired = newNative();
    var current = newNative();
    String username = "expired-f3";
    var oldToken = login(username, "", expired);
    var activeToken = login(username, "", current);
    UUID oldSid = sid(oldToken);
    UUID installation = deviceCredentials.resolve(expired[3]).block(TIMEOUT).id();
    execute(
        "UPDATE "
            + SCHEMA
            + ".device_installations SET created_at = NOW() - INTERVAL '100 days', "
            + "last_used_at = NOW() - INTERVAL '100 days', expires_at = NOW() - INTERVAL '2 days' WHERE id = '"
            + installation
            + "'");
    when(publication.publishRecorded(any(), eq(oldSid), any()))
        .thenReturn(Mono.error(new IllegalStateException("Broker fixture")), Mono.empty());

    removals.runBatch().block(TIMEOUT);
    assertThat(decoder.decode(token(oldToken)).materialize().block(TIMEOUT).isOnError()).isTrue();
    assertThat(decoder.decode(token(activeToken)).block(TIMEOUT).getSubject()).isEqualTo(username);
    assertThat(countRows("device_installations", "id", installation)).isEqualTo(1);
    assertThat(countRows("device_revocation_outbox", "session_id", oldSid)).isEqualTo(1);
    var eventId = org.mockito.ArgumentCaptor.forClass(UUID.class);

    execute(
        "UPDATE "
            + SCHEMA
            + ".device_revocation_outbox SET next_attempt_at = NOW() WHERE session_id = '"
            + oldSid
            + "'");
    removals.runBatch().block(TIMEOUT);
    verify(publication, times(2))
        .publishRecorded(eventId.capture(), eq(oldSid), any(Instant.class));
    assertThat(eventId.getAllValues()).containsOnly(eventId.getValue());
    assertThat(countRows("device_installations", "id", installation)).isEqualTo(1);
    confirmations.confirm(confirmation(eventId.getValue(), oldSid));
    removals.runBatch().block(TIMEOUT);
    assertThat(countRows("device_installations", "id", installation)).isZero();
    assertThat(countRows("device_revocation_outbox", "session_id", oldSid)).isZero();
    assertError(send("GET", "/accounts", null, expired), 401, "device_session_required");
  }

  @Test
  void aStaleWorkerCannotRemoveAReplacementSid() throws Exception {
    var headers = newNative();
    String username = "stale-f3";
    UUID installation = deviceCredentials.resolve(headers[3]).block(TIMEOUT).id();
    login(username, "", headers);
    var stale = deviceAccounts.beginRemoval(installation, username).block(TIMEOUT);
    assertThat(send("DELETE", "/accounts/" + username, null, headers).statusCode()).isEqualTo(204);
    var replacement = login(username, "", headers);

    removals.reconcile(stale).block(TIMEOUT);
    assertThat(decoder.decode(token(replacement)).block(TIMEOUT).getSubject()).isEqualTo(username);
    assertThat(send("GET", "/accounts", null, headers).body()).contains(username, "ready");
  }

  private static String token(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return body(response).path("accessToken").asText();
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "GW_TEST_NS_URL", matches = ".+")
  void missingNsBindingAndLostConfirmationAreReplayedWithoutRemovingTheNewSession()
      throws Exception {
    var revocationExchange = new FanoutExchange("auth.session.revoked.v1", true, false);
    var realPublisher =
        new SessionRevocationPublisher(
            rabbit, JSON, java.time.Clock.systemUTC(), revocationExchange);
    var admin = new RabbitAdmin(rabbit);
    String queue = "gateway.auth.session.revocation-applied.ns.v1";
    var replyQueue = new Queue(queue, true);
    var replyExchange = new DirectExchange("auth.session.revocation-applied.ns.v1", true, false);
    admin.declareExchange(replyExchange);
    admin.declareQueue(replyQueue);
    admin.declareBinding(BindingBuilder.bind(replyQueue).to(replyExchange).with("applied"));
    var listener = rabbitListeners.getListenerContainer("deviceRevocationConfirmation");
    assertThat(listener).isNotNull();
    assertThat(listener.isRunning()).isFalse();

    var headers = newNative();
    var first = login("ack-alice", "", headers);
    UUID oldSid = sid(first);
    when(publication.publishRecorded(any(), eq(oldSid), any()))
        .thenAnswer(
            invocation ->
                realPublisher.publishRecorded(
                    invocation.getArgument(0), oldSid, invocation.getArgument(2)));
    String bob = token(login("ack-bob", "", headers));
    String transport = "/api/v1/notifications/destinations/" + UUID.randomUUID();
    String association = transport + "/association";
    String pushToken = "ExpoPushToken[" + UUID.randomUUID() + "]";
    assertThat(
            push(
                    "PUT",
                    transport,
                    token(first),
                    "{\"platform\":\"android\",\"token\":\"" + pushToken + "\"}")
                .statusCode())
        .isEqualTo(204);
    assertThat(push("PUT", association, token(first), null).statusCode()).isEqualTo(200);
    var bobLease = push("PUT", association, bob, null);
    assertThat(bobLease.statusCode()).isEqualTo(200);

    String nsQueue = "notifications.auth.session.revoked.v1";
    var nsBinding =
        new Binding(
            nsQueue,
            Binding.DestinationType.QUEUE,
            revocationExchange.getName(),
            nsQueue,
            Map.of());
    var witness = new Queue("jira384.fixture." + UUID.randomUUID());
    admin.declareQueue(witness);
    admin.declareBinding(BindingBuilder.bind(witness).to(revocationExchange));
    admin.removeBinding(nsBinding);
    admin.removeBinding(BindingBuilder.bind(new Queue(nsQueue, true)).to(revocationExchange));
    try {
      assertThat(send("DELETE", "/accounts/ack-alice", null, headers).statusCode()).isEqualTo(204);
      assertThat(rabbit.receive(witness.getName(), TIMEOUT.toMillis())).isNotNull();
      assertThat(rabbit.receive(queue, 100)).isNull();
      assertThat(countRows("device_revocation_outbox", "session_id", oldSid)).isEqualTo(1);
    } finally {
      admin.declareBinding(nsBinding);
      admin.deleteQueue(witness.getName());
    }
    makeRevocationDue(oldSid);
    removals.runBatch().block(TIMEOUT);
    var lost = rabbit.receive(queue, TIMEOUT.toMillis());
    assertThat(lost).isNotNull();
    var applied = JSON.readTree(lost.getBody());
    assertThat(applied.path("session_id").asText()).isEqualTo(oldSid.toString());
    assertThat(countRows("device_revocation_outbox", "session_id", oldSid)).isEqualTo(1);
    String replacement = token(login("ack-alice", "", headers));
    assertThat(push("GET", association, replacement, null).statusCode()).isEqualTo(404);
    assertThat(push("PUT", association, replacement, null).statusCode()).isEqualTo(200);

    listener.start();
    try {
      makeRevocationDue(oldSid);
      removals.runBatch().block(TIMEOUT);
      long deadline = System.nanoTime() + TIMEOUT.toNanos();
      while (countRows("device_revocation_outbox", "session_id", oldSid) != 0
          && System.nanoTime() < deadline) {
        Thread.sleep(25);
      }
      assertThat(countRows("device_revocation_outbox", "session_id", oldSid)).isZero();
      var events = org.mockito.ArgumentCaptor.forClass(UUID.class);
      verify(publication, times(3)).publishRecorded(events.capture(), eq(oldSid), any());
      assertThat(events.getAllValues())
          .containsOnly(UUID.fromString(applied.path("event_id").asText()));
      assertThat(push("GET", association, replacement, null).statusCode()).isEqualTo(200);
      assertThat(push("GET", association, bob, null).headers().firstValue("ETag"))
          .isEqualTo(bobLease.headers().firstValue("ETag"));
    } finally {
      listener.stop();
      if (rabbit.getConnectionFactory() instanceof CachingConnectionFactory connection) {
        connection.resetConnection();
      }
    }
  }

  private static void makeRevocationDue(UUID sid) throws SQLException {
    execute(
        "UPDATE "
            + SCHEMA
            + ".device_revocation_outbox SET next_attempt_at = NOW() "
            + "WHERE session_id = '"
            + sid
            + "'");
  }

  private HttpResponse<String> push(String method, String path, String token, String payload)
      throws Exception {
    return sendAbsolute(method, path, payload, "Authorization", "Bearer " + token)
        .get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
  }

  private static byte[] confirmation(UUID event, UUID sid) {
    return ("{\"event_id\":\"" + event + "\",\"session_id\":\"" + sid + "\"}")
        .getBytes(StandardCharsets.UTF_8);
  }

  private UUID sid(HttpResponse<String> response) {
    return UUID.fromString(decoder.decode(token(response)).block(TIMEOUT).getClaimAsString("sid"));
  }

  private static long countRows(String table, String key, UUID value) throws SQLException {
    try (var connection =
            DriverManager.getConnection(
                System.getenv("GW_TEST_POSTGRES_JDBC_URL"),
                System.getenv("GW_TEST_POSTGRES_USERNAME"),
                System.getenv().getOrDefault("GW_TEST_POSTGRES_PASSWORD", ""));
        var statement =
            connection.prepareStatement(
                "SELECT count(*) FROM " + SCHEMA + "." + table + " WHERE " + key + " = ?")) {
      statement.setObject(1, value);
      try (var rows = statement.executeQuery()) {
        rows.next();
        return rows.getLong(1);
      }
    }
  }

  private HttpResponse<String> login(String username, String query, String... headers)
      throws Exception {
    return send(
        "POST",
        "/accounts/login" + query,
        "{\"identifier\":\"" + username + "\",\"password\":\"password\"}",
        headers);
  }

  private String[] newNative() throws Exception {
    var response = send("POST", "", null, "X-Client", "native");
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
    return new String[] {
      "X-Client", "native", NATIVE_HEADER, body(response).get("deviceCredential").asText()
    };
  }

  private HttpResponse<String> send(String method, String path, String body, String... headers)
      throws Exception {
    return sendAsync(method, path, body, headers).get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
  }

  private CompletableFuture<HttpResponse<String>> sendAsync(
      String method, String path, String body, String... headers) {
    return sendAbsolute(method, ROOT + path, body, headers);
  }

  private CompletableFuture<HttpResponse<String>> sendAbsolute(
      String method, String path, String body, String... headers) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(TIMEOUT);
    if (headers.length > 0) {
      request.headers(headers);
    }
    return CLIENT.sendAsync(
        request
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body))
            .header("Content-Type", "application/json")
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static JsonNode body(HttpResponse<String> response) {
    return JSON.readTree(response.body());
  }

  private static void assertError(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    assertThat(body(response).path("error").asText()).isEqualTo(code);
  }

  private static String withSchema(String variable, String option) {
    String url = System.getenv(variable);
    return url + (url.contains("?") ? "&" : "?") + option + "=" + SCHEMA;
  }

  private static void execute(String sql) throws SQLException {
    try (var connection =
            DriverManager.getConnection(
                System.getenv("GW_TEST_POSTGRES_JDBC_URL"),
                System.getenv("GW_TEST_POSTGRES_USERNAME"),
                System.getenv().getOrDefault("GW_TEST_POSTGRES_PASSWORD", ""));
        var statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }
}
