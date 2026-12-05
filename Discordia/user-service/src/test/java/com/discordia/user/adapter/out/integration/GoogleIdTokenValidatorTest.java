package com.discordia.user.adapter.out.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class GoogleIdTokenValidatorTest {

  @Test
  void shouldAcceptValidToken() {
    GoogleIdTokenValidator validator = new GoogleIdTokenValidator(List.of("client-id"));

    assertFalse(
        validator.validate(token("https://accounts.google.com", List.of("client-id"))).hasErrors());
  }

  @Test
  void shouldRejectUnknownIssuer() {
    GoogleIdTokenValidator validator = new GoogleIdTokenValidator(List.of("client-id"));

    assertTrue(
        validator.validate(token("https://evil.example.com", List.of("client-id"))).hasErrors());
  }

  @Test
  void shouldRejectWrongAudience() {
    GoogleIdTokenValidator validator = new GoogleIdTokenValidator(List.of("client-id"));

    assertTrue(
        validator.validate(token("https://accounts.google.com", List.of("other"))).hasErrors());
  }

  @Test
  void shouldSkipAudienceWhenNotConfigured() {
    GoogleIdTokenValidator validator = new GoogleIdTokenValidator(List.of());

    assertFalse(
        validator.validate(token("https://accounts.google.com", List.of("anything"))).hasErrors());
  }

  @Test
  void shouldRejectExpiredToken() {
    GoogleIdTokenValidator validator = new GoogleIdTokenValidator(List.of("client-id"));
    Instant now = Instant.now();
    Jwt expired =
        Jwt.withTokenValue("token")
            .header("alg", "RS256")
            .issuer("https://accounts.google.com")
            .subject("sub")
            .audience(List.of("client-id"))
            .issuedAt(now.minusSeconds(7200))
            .expiresAt(now.minusSeconds(3600))
            .build();

    assertTrue(validator.validate(expired).hasErrors());
  }

  private Jwt token(String issuer, List<String> audience) {
    Instant now = Instant.now();
    return Jwt.withTokenValue("token")
        .header("alg", "RS256")
        .issuer(issuer)
        .subject("sub")
        .audience(audience)
        .issuedAt(now)
        .expiresAt(now.plusSeconds(3600))
        .build();
  }
}
