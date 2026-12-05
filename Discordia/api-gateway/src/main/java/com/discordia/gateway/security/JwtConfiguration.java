package com.discordia.gateway.security;

import com.discordia.gateway.auth.SessionRevocationService;
import com.discordia.gateway.auth.device.LinkedDeviceSessions;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Clock;
import java.time.Duration;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

@Configuration
public class JwtConfiguration {

  @Bean
  SecretKey jwtSecretKey(
      @Value("${DISCORDIA_JWT_SECRET:dev-discordia-jwt-secret-change-me-32bytes}") String secret) {
    if (secret == null || secret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
      throw new IllegalArgumentException("JWT_SECRET debe tener al menos 32 bytes para HS256");
    }
    return new SecretKeySpec(
        secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256");
  }

  @Bean
  JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
  }

  @Bean
  ReactiveJwtDecoder jwtDecoder(
      SecretKey jwtSecretKey,
      @Value("${JWT_ISSUER:https://gateway.discordia.local}") String issuer,
      SessionRevocationService sessionRevocationService,
      LinkedDeviceSessions linkedDeviceSessions) {
    var decoder =
        NimbusReactiveJwtDecoder.withSecretKey(jwtSecretKey)
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
    return token ->
        decoder
            .decode(token)
            .flatMap(
                jwt ->
                    LinkedDeviceSessions.MODE.equals(
                            jwt.getClaimAsString(LinkedDeviceSessions.MODE_CLAIM))
                        ? linkedDeviceSessions.rejectInactive(jwt)
                        : sessionRevocationService.rejectRevoked(jwt));
  }

  @Bean
  Duration jwtAccessTtl(@Value("${JWT_ACCESS_TTL:PT15M}") Duration ttl) {
    if (ttl.isNegative() || ttl.isZero() || ttl.compareTo(Duration.ofHours(1)) > 0) {
      throw new IllegalArgumentException("JWT_ACCESS_TTL debe estar entre 1 segundo y 1 hora");
    }
    return ttl;
  }

  @Bean
  Clock jwtClock() {
    return Clock.systemUTC();
  }
}
