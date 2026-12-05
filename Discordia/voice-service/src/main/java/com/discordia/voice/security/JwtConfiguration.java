package com.discordia.voice.security;

import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Valida los access tokens que firma el gateway, igual que server-service. */
@Configuration
public class JwtConfiguration {

  @Bean
  SecretKey jwtSecretKey(
      @Value("${DISCORDIA_JWT_SECRET:dev-discordia-jwt-secret-change-me-32bytes}") String secret) {
    if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
      throw new IllegalArgumentException(
          "DISCORDIA_JWT_SECRET debe tener al menos 32 bytes para HS256");
    }
    return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
  }

  @Bean
  JwtDecoder jwtDecoder(
      SecretKey jwtSecretKey,
      @Value("${JWT_ISSUER:https://gateway.discordia.local}") String issuer,
      StringRedisTemplate redis) {
    var decoder =
        NimbusJwtDecoder.withSecretKey(jwtSecretKey).macAlgorithm(MacAlgorithm.HS256).build();
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(issuer), new SessionRevocationValidator(redis)));
    return decoder;
  }
}
