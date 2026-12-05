package com.discordia.user.adapter.in.web.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.user.adapter.in.web.dto.ProblemDetail;
import com.discordia.user.application.exception.AvatarDownloadUnavailableException;
import com.discordia.user.application.exception.SignedUrlUnavailableException;
import com.discordia.user.domain.exception.DevicePinLockedException;
import com.discordia.user.domain.exception.EmptyUsernameException;
import com.discordia.user.domain.exception.FederatedProviderUnavailableException;
import com.discordia.user.domain.exception.InvalidCredentialsException;
import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import com.discordia.user.domain.exception.InvalidRecoveryTokenException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.exception.UserAlreadyExistsException;
import com.discordia.user.domain.exception.UserNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;

/**
 * Verifica que el advice global traduzca cada excepción del dominio al código y al detalle que
 * espera el contrato. Antes los handlers estaban repartidos por controller y cada
 * {@code @WebMvcTest} cubría el suyo; al ser global, este test es el que los reemplaza.
 */
class DomainExceptionHandlerTest {

  private final DomainExceptionHandler handler = new DomainExceptionHandler();
  private final HttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/users/x");

  @Test
  void shouldReturn404ForNotFoundExceptions() {
    ResponseEntity<ProblemDetail> user =
        handler.handleNotFound(new UserNotFoundException("missing user"), request);
    ResponseEntity<ProblemDetail> profile =
        handler.handleNotFound(new ProfileNotFoundException("missing profile"), request);

    assertThat(user.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(user.getBody()).extracting(ProblemDetail::detail).isEqualTo("missing user");
    assertThat(profile.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(profile.getBody()).extracting(ProblemDetail::detail).isEqualTo("missing profile");
    assertThat(user.getBody()).extracting(ProblemDetail::instance).isEqualTo("/api/v1/users/x");
  }

  @Test
  void shouldReturn409WhenUserAlreadyExists() {
    ResponseEntity<ProblemDetail> response =
        handler.handleConflict(new UserAlreadyExistsException("Email already in use"), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(response.getBody())
        .extracting(ProblemDetail::detail)
        .isEqualTo("Email already in use");
  }

  @Test
  void shouldFallBackToAccessDeniedWhenForbiddenHasNoMessage() {
    ResponseEntity<ProblemDetail> response =
        handler.handleForbidden(new UserAccessDeniedException(null), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(response.getBody()).extracting(ProblemDetail::detail).isEqualTo("Access denied");
  }

  @Test
  void shouldReturn403ForSpringSecurityAccessDenied() {
    ResponseEntity<ProblemDetail> response =
        handler.handleForbidden(new AccessDeniedException("not the owner"), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(response.getBody()).extracting(ProblemDetail::detail).isEqualTo("not the owner");
  }

  @Test
  void shouldReturn422ForDomainInputValidation() {
    ResponseEntity<ProblemDetail> response =
        handler.handleDomainInputValidation(new EmptyUsernameException(), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    assertThat(response.getBody())
        .extracting(ProblemDetail::detail)
        .isEqualTo("Username cannot be empty");
  }

  @Test
  void shouldKeepRecoveryTokenTitleAndMessageDetail() {
    ResponseEntity<ProblemDetail> response =
        handler.handleInvalidRecoveryToken(new InvalidRecoveryTokenException(), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody())
        .extracting(ProblemDetail::title)
        .isEqualTo("Invalid recovery token");
    assertThat(response.getBody())
        .extracting(ProblemDetail::detail)
        .isEqualTo("Recovery token is invalid or expired");
  }

  @Test
  void shouldReturn401WithFixedDetailForInvalidCredentials() {
    ResponseEntity<ProblemDetail> response =
        handler.handleInvalidCredentials(new InvalidCredentialsException("bad password"), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(response.getBody())
        .extracting(ProblemDetail::detail)
        .isEqualTo("invalid_credentials");
  }

  @Test
  void shouldReturn401WithFixedDetailForInvalidFederatedIdentity() {
    ResponseEntity<ProblemDetail> response =
        handler.handleInvalidFederatedIdentity(
            new InvalidFederatedIdentityException("no such provider"), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(response.getBody())
        .extracting(ProblemDetail::detail)
        .isEqualTo("invalid_federated_identity");
  }

  @Test
  void shouldReturn502WhenFederatedProviderIsUnavailable() {
    ResponseEntity<ProblemDetail> response =
        handler.handleFederatedProviderUnavailable(
            new FederatedProviderUnavailableException("provider down", null), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
    assertThat(response.getBody())
        .extracting(ProblemDetail::detail)
        .isEqualTo("federated_provider_unavailable");
  }

  @Test
  void shouldReturn503WithoutLeakingCauseWhenSigningIsUnavailable() {
    ResponseEntity<ProblemDetail> upload =
        handler.handleSigningUnavailable(
            new SignedUrlUnavailableException(new IllegalStateException("sensitive detail")),
            request);
    ResponseEntity<ProblemDetail> download =
        handler.handleSigningUnavailable(
            new AvatarDownloadUnavailableException(new IllegalStateException("sensitive detail")),
            request);

    assertThat(upload.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(upload.getBody())
        .extracting(ProblemDetail::detail)
        .isEqualTo("Avatar upload signing is temporarily unavailable");
    assertThat(download.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(download.getBody())
        .extracting(ProblemDetail::detail)
        .isEqualTo("Avatar download signing is temporarily unavailable");
  }

  @Test
  void shouldReturn423WithRetryAfterWhenPinIsLocked() {
    ResponseEntity<ProblemDetail> response =
        handler.handleDevicePinLocked(
            new DevicePinLockedException(Instant.now().plusSeconds(120)), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.LOCKED);
    assertThat(Long.parseLong(response.getHeaders().getFirst("Retry-After"))).isBetween(1L, 120L);
  }

  @Test
  void shouldNeverAdvertiseRetryAfterZero() {
    ResponseEntity<ProblemDetail> response =
        handler.handleDevicePinLocked(new DevicePinLockedException(Instant.now()), request);

    assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("1");
  }
}
