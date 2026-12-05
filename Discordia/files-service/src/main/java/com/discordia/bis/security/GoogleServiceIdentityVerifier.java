package com.discordia.bis.security;

import com.discordia.bis.application.exception.InvalidServiceIdentity;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ServiceIdentityVerifier;
import java.util.stream.Stream;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

@Component
public final class GoogleServiceIdentityVerifier implements ServiceIdentityVerifier {
  private final ConfigVault config;
  private final JwtDecoder decoder;

  public GoogleServiceIdentityVerifier(ConfigVault config) {
    this.config = config;
    var google =
        NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();
    google.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer("https://accounts.google.com"),
            jwt ->
                jwt.getExpiresAt() != null
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"))));
    decoder = google;
  }

  @Override
  public String verifySubject(String credential) {
    if (credential == null || credential.isBlank()) throw new InvalidServiceIdentity();
    try {
      var jwt = decoder.decode(credential);
      if (!acceptsConfiguredAudience(jwt)) throw new InvalidServiceIdentity();
      var subject = jwt.getSubject();
      if (subject == null || subject.isBlank()) throw new InvalidServiceIdentity();
      return subject;
    } catch (BadJwtException rejected) {
      throw new InvalidServiceIdentity();
    }
  }

  private boolean acceptsConfiguredAudience(Jwt jwt) {
    var audiences =
        Stream.of(config.messageUploadAudience(), config.avatarUrlAudience())
            .filter(audience -> audience != null && !audience.isBlank())
            .toList();
    return !audiences.isEmpty()
        && jwt.getAudience() != null
        && jwt.getAudience().stream().anyMatch(audiences::contains);
  }
}
