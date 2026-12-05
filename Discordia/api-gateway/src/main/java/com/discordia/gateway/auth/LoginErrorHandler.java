package com.discordia.gateway.auth;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class LoginErrorHandler {

  @ExceptionHandler(InvalidCredentialsException.class)
  ResponseEntity<ErrorBody> invalidCredentials() {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorBody("invalid_credentials"));
  }

  @ExceptionHandler(PinLockedException.class)
  ResponseEntity<ErrorBody> pinLocked(PinLockedException exception) {
    var response = ResponseEntity.status(HttpStatus.LOCKED);
    if (exception.retryAfter() != null) {
      response.header(HttpHeaders.RETRY_AFTER, exception.retryAfter());
    }
    return response.body(new ErrorBody("pin_locked"));
  }

  @ExceptionHandler(InvalidTwoFactorCodeException.class)
  ResponseEntity<ErrorBody> invalidTwoFactorCode() {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(new ErrorBody("invalid_two_factor_code"));
  }

  @ExceptionHandler(InvalidTwoFactorChallengeException.class)
  ResponseEntity<ErrorBody> invalidTwoFactorChallenge(
      InvalidTwoFactorChallengeException exception) {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorBody(exception.error()));
  }

  @ExceptionHandler(TwoFactorChallengeStoreUnavailableException.class)
  ResponseEntity<ErrorBody> twoFactorChallengeStoreUnavailable() {
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
        .body(new ErrorBody("two_factor_challenge_store_unavailable"));
  }

  @ExceptionHandler(IdentityServiceUnavailableException.class)
  ResponseEntity<ErrorBody> identityUnavailable() {
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
        .body(new ErrorBody("identity_service_unavailable"));
  }

  @ExceptionHandler(InvalidFederatedIdentityException.class)
  ResponseEntity<ErrorBody> invalidFederatedIdentity() {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .body(new ErrorBody("invalid_federated_identity"));
  }

  @ExceptionHandler(FederatedProviderUnavailableException.class)
  ResponseEntity<ErrorBody> federatedProviderUnavailable() {
    return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
        .body(new ErrorBody("federated_provider_unavailable"));
  }

  @ExceptionHandler(InvalidRefreshTokenException.class)
  ResponseEntity<ErrorBody> invalidRefreshToken() {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .body(new ErrorBody("invalid_refresh_token"));
  }

  @ExceptionHandler(RefreshTokenStoreUnavailableException.class)
  ResponseEntity<ErrorBody> refreshStoreUnavailable() {
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
        .body(new ErrorBody("refresh_token_store_unavailable"));
  }

  record ErrorBody(String error) {}
}
