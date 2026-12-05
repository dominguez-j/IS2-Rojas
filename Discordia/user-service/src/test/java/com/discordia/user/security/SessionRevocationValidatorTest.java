package com.discordia.user.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.jwt.Jwt;

class SessionRevocationValidatorTest {

  private static final UUID SID = UUID.fromString("00000000-0000-0000-0000-000000000123");

  @Test
  void rejectsARevokedSession() {
    var redis = mock(StringRedisTemplate.class);
    when(redis.hasKey("auth:revoked-session:" + SID)).thenReturn(true);

    var result = new SessionRevocationValidator(redis).validate(jwt(Map.of("sid", SID.toString())));

    assertThat(result.hasErrors()).isTrue();
  }

  @Test
  void acceptsAnActiveSession() {
    var redis = mock(StringRedisTemplate.class);
    when(redis.hasKey("auth:revoked-session:" + SID)).thenReturn(false);

    var result = new SessionRevocationValidator(redis).validate(jwt(Map.of("sid", SID.toString())));

    assertThat(result.hasErrors()).isFalse();
  }

  private Jwt jwt(Map<String, Object> claims) {
    return new Jwt(
        "token", Instant.now(), Instant.now().plusSeconds(60), Map.of("alg", "HS256"), claims);
  }
}
