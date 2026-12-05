package com.discordia.server.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jwt.Jwt;

class UsernameSubjectValidatorTest {
  private final UsernameSubjectValidator validator = new UsernameSubjectValidator();

  @Test
  void acceptsCanonicalSubjectRegardlessOfRedundantUsernameClaim() {
    var token =
        Jwt.withTokenValue("token")
            .header("alg", "HS256")
            .subject("mateo")
            .claim("username", "someone-else")
            .build();
    assertThat(validator.validate(token).hasErrors()).isFalse();
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "Mateo",
        " mateo ",
        "ab",
        "abcdefghijklmnopqrstuvw",
        "a\0bc",
        "123e4567-e89b-12d3-a456-426614174000"
      })
  void rejectsMissingNoncanonicalOrLegacySubject(String subject) {
    var builder = Jwt.withTokenValue("token").header("alg", "HS256").claim("username", "mateo");
    if (subject != null) {
      builder.subject(subject);
    }
    assertThat(validator.validate(builder.build()).hasErrors()).isTrue();
  }
}
