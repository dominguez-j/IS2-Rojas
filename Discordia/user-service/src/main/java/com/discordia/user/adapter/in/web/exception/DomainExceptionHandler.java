package com.discordia.user.adapter.in.web.exception;

import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.accessDeniedDetail;
import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.badGateway;
import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.conflict;
import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.forbidden;
import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.locked;
import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.notFound;
import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.of;
import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.unauthorized;
import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.unprocessable;

import com.discordia.user.adapter.in.web.dto.ProblemDetail;
import com.discordia.user.application.exception.AvatarDownloadUnavailableException;
import com.discordia.user.application.exception.AvatarThumbnailUnavailableException;
import com.discordia.user.application.exception.SignedUrlUnavailableException;
import com.discordia.user.domain.exception.AvatarCropTargetChangedException;
import com.discordia.user.domain.exception.CannotBlockSelfException;
import com.discordia.user.domain.exception.DevicePinLockedException;
import com.discordia.user.domain.exception.EmptyAliasException;
import com.discordia.user.domain.exception.EmptyEmailException;
import com.discordia.user.domain.exception.EmptyProfileUpdateException;
import com.discordia.user.domain.exception.EmptyUsernameException;
import com.discordia.user.domain.exception.FederatedEmailNotVerifiedException;
import com.discordia.user.domain.exception.FederatedProviderUnavailableException;
import com.discordia.user.domain.exception.InvalidAliasException;
import com.discordia.user.domain.exception.InvalidAvatarCropException;
import com.discordia.user.domain.exception.InvalidCredentialsException;
import com.discordia.user.domain.exception.InvalidEmailException;
import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import com.discordia.user.domain.exception.InvalidPasswordException;
import com.discordia.user.domain.exception.InvalidPinException;
import com.discordia.user.domain.exception.InvalidProfileStateSourceException;
import com.discordia.user.domain.exception.InvalidRecoveryTokenException;
import com.discordia.user.domain.exception.InvalidTextInputException;
import com.discordia.user.domain.exception.InvalidTwoFactorCodeException;
import com.discordia.user.domain.exception.InvalidUsernameException;
import com.discordia.user.domain.exception.PasswordMismatchException;
import com.discordia.user.domain.exception.PinRequiresPasswordException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.exception.TooLargeDescriptionException;
import com.discordia.user.domain.exception.TwoFactorCodeRequiredException;
import com.discordia.user.domain.exception.TwoFactorStateException;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.exception.UserAlreadyExistsException;
import com.discordia.user.domain.exception.UserNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Traduce las excepciones del dominio a respuestas RFC 9457. Cada excepción del núcleo pertenece a
 * un único agregado, así que un solo advice global cubre todos los adaptadores de entrada sin
 * ambigüedad entre handlers.
 *
 * <p>Los errores de identidad federada, PIN y 2FA llevan un {@code detail} fijo y no el mensaje de
 * la excepción: son parte del contrato del gateway, no texto de diagnóstico.
 */
@RestControllerAdvice
public class DomainExceptionHandler {

  private static final String INVALID_CREDENTIALS = "invalid_credentials";
  private static final String INVALID_FEDERATED_IDENTITY = "invalid_federated_identity";
  private static final String FEDERATED_PROVIDER_UNAVAILABLE = "federated_provider_unavailable";
  private static final String PIN_LOCKED = "pin_locked";
  private static final String INVALID_TWO_FACTOR_CODE = "invalid_two_factor_code";
  private static final String INVALID_RECOVERY_TOKEN_TITLE = "Invalid recovery token";

  @ExceptionHandler({UserNotFoundException.class, ProfileNotFoundException.class})
  public ResponseEntity<ProblemDetail> handleNotFound(
      RuntimeException ex, HttpServletRequest request) {
    return notFound(ex.getMessage(), request);
  }

  @ExceptionHandler({UserAlreadyExistsException.class, AvatarCropTargetChangedException.class})
  public ResponseEntity<ProblemDetail> handleConflict(
      RuntimeException ex, HttpServletRequest request) {
    return conflict(ex.getMessage(), request);
  }

  @ExceptionHandler({UserAccessDeniedException.class, AccessDeniedException.class})
  public ResponseEntity<ProblemDetail> handleForbidden(
      RuntimeException ex, HttpServletRequest request) {
    return forbidden(accessDeniedDetail(ex), request);
  }

  @ExceptionHandler({
    CannotBlockSelfException.class,
    EmptyAliasException.class,
    InvalidAvatarCropException.class,
    EmptyEmailException.class,
    EmptyProfileUpdateException.class,
    InvalidProfileStateSourceException.class,
    EmptyUsernameException.class,
    InvalidAliasException.class,
    InvalidEmailException.class,
    InvalidPasswordException.class,
    InvalidPinException.class,
    InvalidTextInputException.class,
    InvalidUsernameException.class,
    TooLargeDescriptionException.class
  })
  public ResponseEntity<ProblemDetail> handleDomainInputValidation(
      RuntimeException ex, HttpServletRequest request) {
    return unprocessable(ex.getMessage(), request);
  }

  @ExceptionHandler(InvalidRecoveryTokenException.class)
  public ResponseEntity<ProblemDetail> handleInvalidRecoveryToken(
      InvalidRecoveryTokenException ex, HttpServletRequest request) {
    return of(HttpStatus.BAD_REQUEST, INVALID_RECOVERY_TOKEN_TITLE, ex.getMessage(), request);
  }

  @ExceptionHandler(InvalidCredentialsException.class)
  public ResponseEntity<ProblemDetail> handleInvalidCredentials(
      InvalidCredentialsException ex, HttpServletRequest request) {
    return unauthorized(INVALID_CREDENTIALS, request);
  }

  @ExceptionHandler({
    InvalidFederatedIdentityException.class,
    FederatedEmailNotVerifiedException.class
  })
  public ResponseEntity<ProblemDetail> handleInvalidFederatedIdentity(
      RuntimeException ex, HttpServletRequest request) {
    return unauthorized(INVALID_FEDERATED_IDENTITY, request);
  }

  @ExceptionHandler(FederatedProviderUnavailableException.class)
  public ResponseEntity<ProblemDetail> handleFederatedProviderUnavailable(
      FederatedProviderUnavailableException ex, HttpServletRequest request) {
    return badGateway(FEDERATED_PROVIDER_UNAVAILABLE, request);
  }

  @ExceptionHandler({
    SignedUrlUnavailableException.class,
    AvatarDownloadUnavailableException.class,
    AvatarThumbnailUnavailableException.class
  })
  public ResponseEntity<ProblemDetail> handleSigningUnavailable(
      RuntimeException ex, HttpServletRequest request) {
    return of(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), request);
  }

  @ExceptionHandler(DevicePinLockedException.class)
  public ResponseEntity<ProblemDetail> handleDevicePinLocked(
      DevicePinLockedException ex, HttpServletRequest request) {
    long retryAfterSeconds =
        Math.max(1, Duration.between(Instant.now(), ex.lockedUntil()).toSeconds());
    return ResponseEntity.status(HttpStatus.LOCKED)
        .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds))
        .body(locked(PIN_LOCKED, request).getBody());
  }

  @ExceptionHandler(InvalidTwoFactorCodeException.class)
  public ResponseEntity<ProblemDetail> handleInvalidTwoFactorCode(
      InvalidTwoFactorCodeException ex, HttpServletRequest request) {
    return of(HttpStatus.BAD_REQUEST, INVALID_TWO_FACTOR_CODE, request);
  }

  /**
   * Una contraseña mal reingresada responde 400 y no 401: el cliente reacciona a un 401 refrescando
   * la sesión, cuando lo que corresponde es pedir de nuevo la contraseña.
   */
  @ExceptionHandler({PasswordMismatchException.class, TwoFactorCodeRequiredException.class})
  public ResponseEntity<ProblemDetail> handleReauthenticationFailure(
      RuntimeException ex, HttpServletRequest request) {
    return of(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
  }

  @ExceptionHandler(PinRequiresPasswordException.class)
  public ResponseEntity<ProblemDetail> handlePinRequiresPassword(
      PinRequiresPasswordException ex, HttpServletRequest request) {
    return conflict(ex.getMessage(), request);
  }

  @ExceptionHandler(TwoFactorStateException.class)
  public ResponseEntity<ProblemDetail> handleTwoFactorState(
      TwoFactorStateException ex, HttpServletRequest request) {
    return conflict(ex.getMessage(), request);
  }
}
