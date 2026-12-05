package com.discordia.server.adapter.out.persistence.permissions;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "push-permissions", name = "v2-enabled", havingValue = "true")
public class PostgresPushPermissionRecovery {
  private final JdbcClient jdbc;

  public record Claim(UUID token, OffsetDateTime cutoff) {}

  public Optional<Claim> claim() {
    UUID token = UUID.randomUUID();
    long bucket = Math.floorDiv(Instant.now().getEpochSecond(), 43_200L);
    return jdbc.sql(
            """
        INSERT INTO push_permission_recovery (bucket, cutoff, token, lease_until)
        VALUES (:bucket, now(), :token,
                now() + interval '2 minutes')
        ON CONFLICT (singleton) DO UPDATE SET
          bucket = EXCLUDED.bucket,
          cutoff = CASE WHEN push_permission_recovery.bucket < EXCLUDED.bucket
                        THEN EXCLUDED.cutoff ELSE push_permission_recovery.cutoff END,
          token = EXCLUDED.token, lease_until = EXCLUDED.lease_until, completed = FALSE
        WHERE (push_permission_recovery.bucket < EXCLUDED.bucket
               OR (push_permission_recovery.bucket = EXCLUDED.bucket
                   AND NOT push_permission_recovery.completed))
          AND (push_permission_recovery.lease_until IS NULL
               OR push_permission_recovery.lease_until <= now())
        RETURNING cutoff
        """)
        .param("bucket", bucket)
        .param("token", token)
        .query(OffsetDateTime.class)
        .optional()
        .map(cutoff -> new Claim(token, cutoff));
  }

  public boolean busy() {
    return jdbc.sql("SELECT NOT completed FROM push_permission_recovery WHERE singleton")
        .query(Boolean.class)
        .optional()
        .orElse(false);
  }

  public boolean renew(Claim claim) {
    return jdbc.sql(
                """
        UPDATE push_permission_recovery SET lease_until = now() + interval '2 minutes'
        WHERE singleton AND token = :token AND lease_until > now()
        """)
            .param("token", claim.token())
            .update()
        == 1;
  }

  public void complete(Claim claim) {
    jdbc.sql(
            """
        UPDATE push_permission_recovery SET completed = TRUE, token = NULL, lease_until = NULL
        WHERE singleton AND token = :token AND lease_until > now()
        """)
        .param("token", claim.token())
        .update();
  }
}
