package com.discordia.gateway.auth;

import reactor.core.publisher.Mono;

public interface IdentityClient {
  Mono<PasswordVerification> verify(String identifier, String password);

  Mono<VerifiedUser> verifyFederated(String provider, String idToken);

  Mono<VerifiedUser> verifyPin(String deviceId, String deviceSecret, String pin);

  Mono<TwoFactorVerification> verifyTwoFactor(String username, String code);
}
