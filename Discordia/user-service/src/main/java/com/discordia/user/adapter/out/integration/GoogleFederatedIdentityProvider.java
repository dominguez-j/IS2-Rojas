package com.discordia.user.adapter.out.integration;

import com.discordia.user.application.port.out.FederatedIdentityProviderPort;
import com.discordia.user.application.result.FederatedUserInfo;
import com.discordia.user.domain.exception.FederatedProviderUnavailableException;
import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import java.io.IOException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

public class GoogleFederatedIdentityProvider implements FederatedIdentityProviderPort {

  private static final String GOOGLE = "google";

  private final JwtDecoder decoder;

  public GoogleFederatedIdentityProvider(JwtDecoder decoder) {
    this.decoder = decoder;
  }

  @Override
  public FederatedUserInfo verify(String provider, String idToken) {
    if (provider == null || !GOOGLE.equalsIgnoreCase(provider.strip())) {
      throw new InvalidFederatedIdentityException("Unsupported federated provider");
    }

    Jwt jwt;
    try {
      jwt = decoder.decode(idToken);
    } catch (JwtException ex) {
      if (isProviderUnavailable(ex)) {
        throw new FederatedProviderUnavailableException(
            "The federated identity provider is unavailable", ex);
      }
      throw new InvalidFederatedIdentityException("Invalid federated identity token");
    }

    String subject = jwt.getSubject();
    String email = jwt.getClaimAsString("email");
    if (subject == null || subject.isBlank() || email == null || email.isBlank()) {
      throw new InvalidFederatedIdentityException("Missing subject or email claim");
    }

    return new FederatedUserInfo(GOOGLE, subject, email, isEmailVerified(jwt));
  }

  private boolean isEmailVerified(Jwt jwt) {
    Object claim = jwt.getClaim("email_verified");
    if (claim instanceof Boolean verified) {
      return verified;
    }
    return claim != null && "true".equalsIgnoreCase(claim.toString());
  }

  private boolean isProviderUnavailable(Throwable throwable) {
    Throwable current = throwable;
    while (current != null) {
      if (current instanceof IOException) {
        return true;
      }
      String name = current.getClass().getSimpleName();
      if (name.contains("ResourceAccess") || name.contains("Timeout") || name.contains("Connect")) {
        return true;
      }
      current = current.getCause();
    }
    return false;
  }
}
