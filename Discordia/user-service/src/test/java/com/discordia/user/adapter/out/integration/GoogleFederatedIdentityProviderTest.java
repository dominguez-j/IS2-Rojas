package com.discordia.user.adapter.out.integration;

import static org.junit.jupiter.api.Assertions.*;

import com.discordia.user.application.result.FederatedUserInfo;
import com.discordia.user.domain.exception.FederatedProviderUnavailableException;
import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import java.io.IOException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

class GoogleFederatedIdentityProviderTest {

  @Test
  void shouldExtractVerifiedIdentityClaims() {
    GoogleFederatedIdentityProvider provider =
        new GoogleFederatedIdentityProvider(jwtDecoder(googleJwt(true)));

    FederatedUserInfo info = provider.verify("google", "id-token");

    assertEquals("google", info.provider());
    assertEquals("subject-1", info.subject());
    assertEquals("user@example.com", info.email());
    assertTrue(info.emailVerified());
  }

  @Test
  void shouldAcceptStringEmailVerifiedClaim() {
    GoogleFederatedIdentityProvider provider =
        new GoogleFederatedIdentityProvider(jwtDecoder(googleJwt("true")));

    assertTrue(provider.verify("google", "id-token").emailVerified());
  }

  @Test
  void shouldRejectUnsupportedProvider() {
    GoogleFederatedIdentityProvider provider =
        new GoogleFederatedIdentityProvider(jwtDecoder(googleJwt(true)));

    assertThrows(
        InvalidFederatedIdentityException.class, () -> provider.verify("github", "id-token"));
  }

  @Test
  void shouldRejectInvalidToken() {
    JwtDecoder decoder =
        token -> {
          throw new JwtException("bad token");
        };
    GoogleFederatedIdentityProvider provider = new GoogleFederatedIdentityProvider(decoder);

    assertThrows(
        InvalidFederatedIdentityException.class, () -> provider.verify("google", "id-token"));
  }

  @Test
  void shouldReportProviderUnavailableOnNetworkFailure() {
    JwtDecoder decoder =
        token -> {
          throw new JwtException("cannot fetch jwks", new IOException("connection refused"));
        };
    GoogleFederatedIdentityProvider provider = new GoogleFederatedIdentityProvider(decoder);

    assertThrows(
        FederatedProviderUnavailableException.class, () -> provider.verify("google", "id-token"));
  }

  @Test
  void shouldRejectTokenWithoutSubject() {
    Jwt jwt =
        Jwt.withTokenValue("token")
            .header("alg", "RS256")
            .claim("email", "user@example.com")
            .claim("email_verified", true)
            .build();
    GoogleFederatedIdentityProvider provider = new GoogleFederatedIdentityProvider(jwtDecoder(jwt));

    assertThrows(
        InvalidFederatedIdentityException.class, () -> provider.verify("google", "id-token"));
  }

  private JwtDecoder jwtDecoder(Jwt jwt) {
    return token -> jwt;
  }

  private Jwt googleJwt(Object emailVerified) {
    Instant now = Instant.now();
    return Jwt.withTokenValue("token")
        .header("alg", "RS256")
        .issuer("https://accounts.google.com")
        .subject("subject-1")
        .claim("email", "user@example.com")
        .claim("email_verified", emailVerified)
        .issuedAt(now)
        .expiresAt(now.plusSeconds(3600))
        .build();
  }
}
