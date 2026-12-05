package com.discordia.gateway.auth;

import com.discordia.gateway.auth.device.LinkedDeviceSessions;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class AccessTokenService {

  private final JwtEncoder encoder;
  private final Duration ttl;

  private final String issuer;

  private final Clock clock;

  public AccessTokenService(
      JwtEncoder encoder,
      Duration jwtAccessTtl,
      @Value("${JWT_ISSUER:https://gateway.discordia.local}") String issuer,
      Clock clock) {
    this.encoder = encoder;
    this.ttl = jwtAccessTtl;
    this.issuer = issuer;
    this.clock = clock;
  }

  public String issue(AuthenticatedSession session) {
    return issue(session, null);
  }

  public String issueLinked(AuthenticatedSession session, UUID installation) {
    return issue(session, installation);
  }

  private String issue(AuthenticatedSession session, UUID installation) {
    VerifiedUser user = session.user();
    Instant issuedAt = clock.instant();
    var claims =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(user.username())
            .issuedAt(issuedAt)
            .expiresAt(issuedAt.plus(ttl))
            .id(UUID.randomUUID().toString())
            .claim("username", user.username())
            .claim("roles", List.of(user.role().name()))
            .claim("sid", session.sessionId().toString());
    if (installation != null) {
      claims
          .claim(LinkedDeviceSessions.MODE_CLAIM, LinkedDeviceSessions.MODE)
          .claim(LinkedDeviceSessions.INSTALLATION_CLAIM, installation.toString());
    }
    var header = JwsHeader.with(MacAlgorithm.HS256).build();
    return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
  }

  public long ttlSeconds() {
    return ttl.toSeconds();
  }
}
