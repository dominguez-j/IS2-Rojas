package com.discordia.gateway.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.gateway.TestJwtKeys;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

class UserServiceIdentityClientTest {

  private HttpServer server;
  private final AtomicInteger status = new AtomicInteger(200);
  private final AtomicReference<String> body = new AtomicReference<>();
  private final AtomicReference<String> receivedBody = new AtomicReference<>();
  private final AtomicReference<String> receivedAuthorization = new AtomicReference<>();
  private UserServiceIdentityClient client;

  @BeforeEach
  void setUp() throws IOException {
    status.set(200);
    body.set("{\"username\":\"mateo\",\"role\":\"STAFF\"}");
    server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    com.sun.net.httpserver.HttpHandler handler =
        exchange -> {
          receivedAuthorization.set(
              exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
          receivedBody.set(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          byte[] response = body.get().getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          if (status.get() == 423) {
            exchange.getResponseHeaders().add(HttpHeaders.RETRY_AFTER, "300");
          }
          if (response.length == 0) {
            exchange.sendResponseHeaders(status.get(), -1);
            exchange.close();
            return;
          }
          exchange.sendResponseHeaders(status.get(), response.length);
          try (OutputStream os = exchange.getResponseBody()) {
            os.write(response);
          }
        };
    server.createContext("/internal/identity/federated", handler);
    server.createContext("/internal/identity/pin", handler);
    server.createContext("/internal/identity/verify", handler);
    server.createContext("/internal/identity/two-factor", handler);
    server.start();
    client =
        new UserServiceIdentityClient(
            WebClient.builder(),
            "http://localhost:" + server.getAddress().getPort(),
            TestJwtKeys.INTERNAL_IDENTITY_SECRET);
  }

  @AfterEach
  void tearDown() {
    server.stop(0);
  }

  @Test
  void enviaLaCredencialInternaAlVerificarIdentidad() {
    AtomicReference<ClientRequest> captured = new AtomicReference<>();
    WebClient.Builder builder =
        WebClient.builder()
            .exchangeFunction(
                request -> {
                  captured.set(request);
                  return Mono.just(ClientResponse.create(HttpStatus.UNAUTHORIZED).build());
                });
    var credentialClient =
        new UserServiceIdentityClient(
            builder, "https://users.example.com", TestJwtKeys.INTERNAL_IDENTITY_SECRET);

    credentialClient
        .verify("test@example.com", "password")
        .onErrorComplete(InvalidCredentialsException.class)
        .block();
    assertThat(captured.get().headers().getFirst(HttpHeaders.AUTHORIZATION))
        .isEqualTo("Internal " + TestJwtKeys.INTERNAL_IDENTITY_SECRET);
  }

  @Test
  void returnsVerifiedUserOnSuccess() {
    VerifiedUser user = client.verifyFederated("google", "id-token").block();

    assertThat(user).isNotNull();
    assertThat(user.username()).isEqualTo("mateo");
    assertThat(user.role()).isEqualTo(PlatformRole.STAFF);
    assertThat(receivedAuthorization.get())
        .isEqualTo("Internal " + TestJwtKeys.INTERNAL_IDENTITY_SECRET);
    assertThat(receivedBody.get())
        .contains("\"provider\":\"google\"")
        .contains("\"idToken\":\"id-token\"");
  }

  @Test
  void mapsUnauthorizedToInvalidFederatedIdentity() {
    status.set(401);
    body.set("{\"detail\":\"invalid_federated_identity\"}");

    assertThatThrownBy(() -> client.verifyFederated("google", "id-token").block())
        .isInstanceOf(InvalidFederatedIdentityException.class);
  }

  @Test
  void mapsBadRequestToInvalidFederatedIdentity() {
    status.set(400);
    body.set("{\"detail\":\"invalid\"}");

    assertThatThrownBy(() -> client.verifyFederated("google", "id-token").block())
        .isInstanceOf(InvalidFederatedIdentityException.class);
  }

  @Test
  void mapsBadGatewayToFederatedProviderUnavailable() {
    status.set(502);
    body.set("{\"detail\":\"federated_provider_unavailable\"}");

    assertThatThrownBy(() -> client.verifyFederated("google", "id-token").block())
        .isInstanceOf(FederatedProviderUnavailableException.class);
  }

  @Test
  void mapsServerErrorToIdentityServiceUnavailable() {
    status.set(500);
    body.set("{\"detail\":\"boom\"}");

    assertThatThrownBy(() -> client.verifyFederated("google", "id-token").block())
        .isInstanceOf(IdentityServiceUnavailableException.class);
  }

  @Test
  void mapsEmptyBodyToIdentityServiceUnavailable() {
    body.set("");

    assertThatThrownBy(() -> client.verifyFederated("google", "id-token").block())
        .isInstanceOf(IdentityServiceUnavailableException.class);
  }

  @Test
  void rejectsResponseWithoutValidUsername() {
    body.set("{\"username\":\"\",\"role\":\"USER\"}");

    assertThatThrownBy(() -> client.verifyFederated("google", "id-token").block())
        .isInstanceOf(IdentityServiceUnavailableException.class);
  }

  @Test
  void verifyPinDevuelveElUsuarioVerificado() {
    VerifiedUser user = client.verifyPin("device-1234", "secret", "482915").block();

    assertThat(user.username()).isEqualTo("mateo");
    assertThat(receivedBody.get())
        .contains("\"deviceId\":\"device-1234\"", "\"deviceSecret\":\"secret\"");
  }

  @Test
  void verifyPinMapeaUnauthorizedAInvalidCredentials() {
    status.set(401);
    body.set("{\"detail\":\"invalid_credentials\"}");

    assertThatThrownBy(() -> client.verifyPin("device-1234", "secret", "000000").block())
        .isInstanceOf(InvalidCredentialsException.class);
  }

  @Test
  void verifyPinMapeaLockedAPinLockedConRetryAfter() {
    status.set(423);
    body.set("{\"detail\":\"pin_locked\"}");

    assertThatThrownBy(() -> client.verifyPin("device-1234", "secret", "000000").block())
        .isInstanceOfSatisfying(
            PinLockedException.class, error -> assertThat(error.retryAfter()).isEqualTo("300"));
  }

  @Test
  void verifyInformaSiLaCuentaPideSegundoFactor() {
    body.set("{\"username\":\"mateo\",\"role\":\"USER\",\"twoFactorRequired\":true}");

    PasswordVerification verification = client.verify("mateo", "password").block();

    assertThat(verification.twoFactorRequired()).isTrue();
    assertThat(verification.user().username()).isEqualTo("mateo");
  }

  @Test
  void verifyAsumeSinSegundoFactorSiUsersServiceNoLoInforma() {
    PasswordVerification verification = client.verify("mateo", "password").block();

    assertThat(verification.twoFactorRequired()).isFalse();
  }

  @Test
  void verifyTwoFactorDevuelveElUsoDeCodigosDeRecuperacion() {
    body.set(
        "{\"username\":\"mateo\",\"role\":\"USER\",\"recoveryCodeUsed\":true,"
            + "\"remainingRecoveryCodes\":9}");

    TwoFactorVerification verification = client.verifyTwoFactor("mateo", "k7mq-2xpd").block();

    assertThat(verification.recoveryCodeUsed()).isTrue();
    assertThat(verification.remainingRecoveryCodes()).isEqualTo(9);
    assertThat(receivedBody.get()).contains("\"username\":\"mateo\"", "\"code\":\"k7mq-2xpd\"");
  }

  @Test
  void verifyTwoFactorMapeaBadRequestACodigoInvalido() {
    status.set(400);
    body.set("{\"detail\":\"invalid_two_factor_code\"}");

    assertThatThrownBy(() -> client.verifyTwoFactor("mateo", "000000").block())
        .isInstanceOf(InvalidTwoFactorCodeException.class);
  }

  @Test
  void verifyTwoFactorMapeaUnauthorizedAServicioNoDisponible() {
    status.set(401);
    body.set("");

    assertThatThrownBy(() -> client.verifyTwoFactor("mateo", "000000").block())
        .isInstanceOf(IdentityServiceUnavailableException.class);
  }
}
