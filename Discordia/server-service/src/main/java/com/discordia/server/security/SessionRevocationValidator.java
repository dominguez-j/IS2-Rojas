package com.discordia.server.security;

import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/** Rechaza access tokens cuya sesión fue revocada por el API Gateway. */
final class SessionRevocationValidator implements OAuth2TokenValidator<Jwt> {

  private static final String KEY_PREFIX = "auth:revoked-session:";
  private final StringRedisTemplate redis;

  SessionRevocationValidator(StringRedisTemplate redis) {
    this.redis = redis;
  }

  @Override
  public OAuth2TokenValidatorResult validate(Jwt token) {
    UUID sessionId;
    try {
      sessionId = UUID.fromString(token.getClaimAsString("sid"));
    } catch (RuntimeException error) {
      return failure("Access token sin session id válido");
    }

    try {
      return Boolean.TRUE.equals(redis.hasKey(KEY_PREFIX + sessionId))
          ? failure("La sesión fue revocada")
          : OAuth2TokenValidatorResult.success();
    } catch (RuntimeException error) {
      return failure("No se pudo verificar la sesión");
    }
  }

  private OAuth2TokenValidatorResult failure(String description) {
    return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", description, null));
  }
}
