package com.discordia.server.security;

import com.discordia.server.domain.model.Username;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

final class UsernameSubjectValidator implements OAuth2TokenValidator<Jwt> {
  @Override
  public OAuth2TokenValidatorResult validate(Jwt token) {
    try {
      String subject = token.getSubject();
      if (new Username(subject).value().equals(subject)) {
        return OAuth2TokenValidatorResult.success();
      }
    } catch (IllegalArgumentException error) {
      // Reject malformed or legacy UUID subjects without interpreting other claims as identity.
    }
    return OAuth2TokenValidatorResult.failure(
        new OAuth2Error("invalid_token", "JWT subject must be a canonical username", null));
  }
}
