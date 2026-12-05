package com.discordia.server.adapter.out.persistence.permissions;

import com.discordia.server.application.event.PushPermissionsPending;
import com.discordia.server.application.service.PushPermissionGenerationWindow;
import com.discordia.server.application.service.PushPermissionRetry;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "push-permissions", name = "v2-enabled", havingValue = "true")
public class PostgresPushGenerationJobs {
  private final JdbcClient jdbc;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  public record Dispatch(String key, UUID request, String phase, Long generation, UUID lease) {}

  @Transactional
  public void scheduleWindow() {
    long current = lockGeneration();
    if (current == 1) {
      enqueue("bootstrap", "allocate");
    } else {
      enqueue(windowKey(), "allocate");
    }
    events.publishEvent(PushPermissionsPending.INSTANCE);
  }

  @Transactional
  public void requestSync(UUID obligation, long rejectedGeneration, long adoptedGeneration) {
    long current = lockGeneration();
    boolean pending =
        jdbc.sql(
                """
        SELECT EXISTS (SELECT 1 FROM push_permission_obligations
            WHERE event_id = :event AND generation = :generation AND completed_at IS NULL)
        """)
            .param("event", obligation)
            .param("generation", rejectedGeneration)
            .query(Boolean.class)
            .single();
    if (!pending || adoptedGeneration <= rejectedGeneration) return;
    if (adoptedGeneration > current) {
      enqueue("sync:" + adoptedGeneration, "query");
    } else {
      refreshObligations(current);
    }
    events.publishEvent(PushPermissionsPending.SYNC_REQUESTED);
  }

  public Optional<Dispatch> claim() {
    return claim(null);
  }

  public Optional<Dispatch> claim(OffsetDateTime cutoff) {
    UUID lease = UUID.randomUUID();
    return jdbc.sql(
            """
        WITH candidate AS (
          SELECT operation_key FROM push_permission_generation_jobs
          WHERE completed_at IS NULL AND next_attempt_at <= clock_timestamp() AND next_attempt_at <= COALESCE(:cutoff, clock_timestamp())
            AND (lease_until IS NULL OR lease_until <= clock_timestamp())
          ORDER BY next_attempt_at, operation_key LIMIT 1 FOR UPDATE SKIP LOCKED
        )
        UPDATE push_permission_generation_jobs job
        SET lease_token = :lease, lease_until = clock_timestamp() + interval '30 seconds',
            attempts = job.attempts + 1,
            next_attempt_at = clock_timestamp() + CASE
              WHEN job.attempts >= 2 THEN interval '1 hour'
              WHEN job.attempts = 1 THEN interval '2 minutes'
              ELSE interval '1 minute'
            END
        FROM candidate WHERE job.operation_key = candidate.operation_key
        RETURNING job.operation_key, job.request_id, job.phase, job.generation
        """)
        .param("cutoff", cutoff, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
        .param("lease", lease)
        .query(
            (row, index) ->
                new Dispatch(
                    row.getString("operation_key"),
                    row.getObject("request_id", UUID.class),
                    row.getString("phase"),
                    row.getObject("generation", Long.class),
                    lease))
        .optional();
  }

  public void release(Dispatch dispatch) {
    jdbc.sql(
            """
        UPDATE push_permission_generation_jobs SET lease_token = NULL, lease_until = NULL
        WHERE request_id = :request AND lease_token = :lease
        """)
        .param("request", dispatch.request())
        .param("lease", dispatch.lease())
        .update();
  }

  public Optional<Instant> nextDue() {
    return jdbc.sql(
            """
        SELECT GREATEST(next_attempt_at, COALESCE(lease_until, next_attempt_at))
        FROM push_permission_generation_jobs WHERE completed_at IS NULL ORDER BY 1 LIMIT 1
        """)
        .query(OffsetDateTime.class)
        .optional()
        .map(OffsetDateTime::toInstant);
  }

  @Transactional
  public void receive(UUID request, String status, long generation, long adopted) {
    long current = lockGeneration();
    var pending =
        jdbc.sql(
                """
        SELECT operation_key, phase FROM push_permission_generation_jobs
        WHERE request_id = :request AND completed_at IS NULL FOR UPDATE
        """)
            .param("request", request)
            .query(
                (row, index) -> new Pending(row.getString("operation_key"), row.getString("phase")))
            .optional();
    if (pending.isEmpty()) return;
    var job = pending.orElseThrow();
    if ("query".equals(job.phase())
        && adopted < Long.parseLong(job.key().substring("sync:".length()))) {
      return;
    }
    if ("allocate".equals(job.phase()) && "allocated".equals(status) && generation > adopted) {
      jdbc.sql(
              """
          UPDATE push_permission_generation_jobs
          SET phase = 'activate', request_id = :new, generation = :generation, attempts = 0,
              next_attempt_at = clock_timestamp(), lease_token = NULL, lease_until = NULL
          WHERE request_id = :request
          """)
          .param("new", UUID.randomUUID())
          .param("generation", generation)
          .param("request", request)
          .update();
    } else if (isComplete(job.phase(), status, generation, adopted)) {
      if (adopted > current) {
        jdbc.sql(
                "UPDATE push_permission_delivery_state SET generation = :generation WHERE singleton")
            .param("generation", adopted)
            .update();
      }
      refreshObligations(Math.max(adopted, current));
      jdbc.sql(
              """
          UPDATE push_permission_generation_jobs SET completed_at = clock_timestamp()
          WHERE request_id = :request
          """)
          .param("request", request)
          .update();
      if ("bootstrap".equals(job.key())) {
        jdbc.sql(
                """
            INSERT INTO push_permission_generation_jobs
                (operation_key, request_id, phase, completed_at)
            VALUES (:key, :request, 'allocate', clock_timestamp()) ON CONFLICT DO NOTHING
            """)
            .param("key", windowKey())
            .param("request", UUID.randomUUID())
            .update();
      }
    } else {
      return;
    }
    events.publishEvent(PushPermissionsPending.INSTANCE);
  }

  private static boolean isComplete(String phase, String status, long generation, long adopted) {
    return switch (phase) {
      case "allocate" -> "allocated".equals(status) && generation <= adopted;
      case "activate" ->
          ("activated".equals(status) || "GENERACION_PASADA".equals(status))
              && generation <= adopted;
      case "query" -> "current".equals(status) && generation == adopted;
      default -> false;
    };
  }

  private long lockGeneration() {
    return jdbc.sql(
            "SELECT generation FROM push_permission_delivery_state WHERE singleton FOR UPDATE")
        .query(Long.class)
        .single();
  }

  private String windowKey() {
    return "daily:" + PushPermissionGenerationWindow.latest(clock.instant());
  }

  private void enqueue(String key, String phase) {
    jdbc.sql(
            """
        INSERT INTO push_permission_generation_jobs (operation_key, request_id, phase)
        VALUES (:key, :request, :phase) ON CONFLICT DO NOTHING
        """)
        .param("key", key)
        .param("request", UUID.randomUUID())
        .param("phase", phase)
        .update();
  }

  private void refreshObligations(long generation) {
    jdbc.sql(
            """
        UPDATE push_permission_obligations o
        SET generation = :generation, last_error = NULL,
            next_attempt_at = CASE WHEN o.attempts < :max THEN clock_timestamp()
                ELSE o.next_attempt_at END, lease_token = NULL, lease_until = NULL,
            reader_revision = COALESCE((
                SELECT r.revision FROM push_permission_revisions r
                WHERE r.scope_kind = 'readers' AND r.scope_id = CAST(o.server_id AS text)), 0),
            membership_revisions = COALESCE((
                SELECT jsonb_object_agg(account, COALESCE(r.revision, 0))
                FROM jsonb_object_keys(o.membership_revisions) AS account
                LEFT JOIN push_permission_revisions r
                    ON r.scope_kind = 'memberships' AND r.scope_id = account), '{}'::jsonb)
        WHERE o.completed_at IS NULL AND o.exhausted_at IS NULL AND o.generation < :generation
        """)
        .param("generation", generation)
        .param("max", PushPermissionRetry.MAX_ATTEMPTS)
        .update();
  }

  private record Pending(String key, String phase) {}
}
