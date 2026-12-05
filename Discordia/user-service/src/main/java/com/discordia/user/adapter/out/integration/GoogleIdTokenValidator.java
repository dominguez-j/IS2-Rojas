package com.discordia.user.adapter.out.integration;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;

public class GoogleIdTokenValidator implements OAuth2TokenValidator<Jwt> {

  private static final Set<String> VALID_ISSUERS =
      Set.of("https://accounts.google.com", "accounts.google.com");

  private final OAuth2TokenValidator<Jwt> defaults = JwtValidators.createDefault();
  private final Set<String> allowedClientIds;

  public GoogleIdTokenValidator(Collection<String> allowedClientIds) {
    this.allowedClientIds = Set.copyOf(allowedClientIds);
  }

  @Override
  public OAuth2TokenValidatorResult validate(Jwt token) {
    OAuth2TokenValidatorResult timestamps = defaults.validate(token);
    if (timestamps.hasErrors()) {
      return timestamps;
    }
    String issuer = token.getClaimAsString("iss");
    if (issuer == null || !VALID_ISSUERS.contains(issuer)) {
      return invalid("Invalid issuer");
    }
    if (!allowedClientIds.isEmpty()) {
      List<String> audience = token.getAudience();
      boolean matches = audience != null && audience.stream().anyMatch(allowedClientIds::contains);
      if (!matches) {
        return invalid("Invalid audience");
      }
    }
    return OAuth2TokenValidatorResult.success();
  }

  private OAuth2TokenValidatorResult invalid(String description) {
    return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", description, null));
  }
}
